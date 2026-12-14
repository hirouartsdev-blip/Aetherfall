package dev.aetherfall.lwe.economy;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.caravan.Caravan;
import dev.aetherfall.lwe.sim.civ.DiplomaticStatus;
import dev.aetherfall.lwe.sim.diplomacy.Motive;
import dev.aetherfall.lwe.sim.diplomacy.RelationsBook;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.Comparator;
import java.util.Locale;
import java.util.Map;

/**
 * Comandos de administrador da economia e da diplomacia (entram embaixo de {@code /lwe}):
 * <ul>
 *   <li>{@code /lwe caravan list} — caravanas e patrulhas na estrada e carga perdida;</li>
 *   <li>{@code /lwe caravan send <vila>} — a vila onde você está manda uma caravana agora;</li>
 *   <li>{@code /lwe caravan council} — a vila onde você está pensa em mandar caravana (ignora o "uma por dia");</li>
 *   <li>{@code /lwe territory} — terra de cada vila (centro e raio) e onde terras de povos diferentes se encostam;</li>
 *   <li>{@code /lwe prices} — preços na vila onde você está (o que falta fica caro);</li>
 *   <li>{@code /lwe diplomacy} — estado entre os povos, tensão, cansaço, motivo da guerra;</li>
 *   <li>{@code /lwe diplomacy declare|truce|peace <povo> <povo>} — força uma mudança;</li>
 *   <li>{@code /lwe diplomacy day} — roda um dia de diplomacia agora.</li>
 * </ul>
 */
public final class EconomyCommands {
    private static final SimpleCommandExceptionType NO_SIM = new SimpleCommandExceptionType(Component.literal("Simulação desligada"));
    private static final SimpleCommandExceptionType NO_SETTLEMENT = new SimpleCommandExceptionType(Component.literal("Nenhuma vila aqui"));

    private EconomyCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2))
                .then(Commands.literal("caravan")
                        .then(Commands.literal("list").executes(EconomyCommands::list))
                        .then(Commands.literal("council").executes(EconomyCommands::council))
                        .then(Commands.literal("send").then(Commands.argument("to", StringArgumentType.greedyString())
                                .executes(EconomyCommands::send))))
                .then(Commands.literal("prices").executes(EconomyCommands::prices))
                .then(Commands.literal("territory").executes(EconomyCommands::territory))
                .then(Commands.literal("diplomacy").executes(EconomyCommands::diplomacy)
                        .then(Commands.literal("day").executes(c -> {
                            sim().diplomacyService().day(now(c));
                            return diplomacy(c);
                        }))
                        .then(change("declare")).then(change("truce")).then(change("peace"))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> change(String what) {
        return Commands.literal(what).then(Commands.argument("a", StringArgumentType.string())
                .then(Commands.argument("b", StringArgumentType.string()).executes(c -> {
                    WorldSim sim = sim();
                    Key a = Key.parse(StringArgumentType.getString(c, "a")), b = Key.parse(StringArgumentType.getString(c, "b"));
                    if (sim.definitions().civilization(a).isEmpty() || sim.definitions().civilization(b).isEmpty() || a.equals(b))
                        throw new SimpleCommandExceptionType(Component.literal("Povo desconhecido (ex.: livingworld:illager_empire)")).create();
                    long now = now(c);
                    switch (what) {
                        case "declare" -> sim.diplomacyService().declare(a, b, Motive.ADMIN, now);
                        case "truce" -> sim.diplomacyService().truce(a, b, "ordem do administrador", now);
                        default -> sim.diplomacyService().peace(a, b, now);
                    }
                    return diplomacy(c);
                })));
    }

    static WorldSim sim() throws CommandSyntaxException {
        return LweServer.get().flatMap(LweServer::sim).orElseThrow(NO_SIM::create);
    }

    static long now(CommandContext<CommandSourceStack> c) {
        return c.getSource().getServer().overworld().getGameTime();
    }

    static Settlement here(CommandContext<CommandSourceStack> c, WorldSim sim) throws CommandSyntaxException {
        var where = DimensionKeys.location(c.getSource().getLevel(), c.getSource().getPosition());
        return sim.communities().settlements().stream()
                .filter(s -> s.center().horizontalDistance(where) <= s.radius())
                .min(Comparator.comparingDouble(s -> s.center().horizontalDistance(where)))
                .orElseThrow(NO_SETTLEMENT::create);
    }

    private static String name(WorldSim sim, java.util.UUID id) {
        return sim.communities().settlement(id).map(Settlement::name).orElse("?");
    }

    private static int list(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        var all = sim.caravans().book().all();
        c.getSource().sendSystemMessage(Component.literal("§6Na estrada: " + all.size()));
        for (Caravan k : all) {
            long bodies = k.members().stream().filter(sim::isEmbodied).count();
            String dest = k.kind() == Caravan.Kind.PATROL ? "patrulha atrás de " + k.foe() : "→ " + k.dest().map(id -> name(sim, id)).orElse("?");
            c.getSource().sendSystemMessage(Component.literal(String.format(Locale.ROOT, "%s %s · %s · %d pessoas (%d com corpo) · em %.0f %.0f · carga %s · volta %s",
                    name(sim, k.home()), dest, k.phase(), k.members().size(), bodies, k.position().x(), k.position().z(), k.cargo(), k.payment())));
        }
        for (var sp : sim.caravans().book().spills()) {
            c.getSource().sendSystemMessage(Component.literal(String.format(Locale.ROOT, "§7carga perdida de %s em %.0f %.0f (%s): %s",
                    name(sim, sp.home()), sp.where().x(), sp.where().z(), sp.foe(), sp.items())));
        }
        return all.size();
    }

    private static int council(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = here(c, sim);
        var k = sim.caravans().council(s, now(c));
        c.getSource().sendSystemMessage(Component.literal(k.isPresent()
                ? "Caravana de " + s.name() + " saiu: " + k.get().cargo() + " (" + k.get().kind() + ")"
                : s.name() + " não mandou caravana (nada sobrando que falte a uma vila amiga perto, ninguém para levar, ou descansando)"));
        return k.isPresent() ? 1 : 0;
    }

    private static int send(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement from = here(c, sim);
        String name = StringArgumentType.getString(c, "to");
        Settlement to = sim.communities().settlements().stream().filter(x -> x.name().equalsIgnoreCase(name)).findFirst()
                .orElseThrow(NO_SETTLEMENT::create);
        var k = sim.caravans().send(from, to, now(c));
        c.getSource().sendSystemMessage(Component.literal(k.isPresent()
                ? "Caravana de " + from.name() + " para " + to.name() + ": " + k.get().cargo()
                : "Nada sobrando em " + from.name() + " que falte em " + to.name() + " (ou já tem caravana fora)"));
        return k.isPresent() ? 1 : 0;
    }

    private static int territory(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        var all = new java.util.ArrayList<>(sim.communities().settlements());
        all.removeIf(Settlement::abandoned);
        all.sort(Comparator.comparing(Settlement::name));
        StringBuilder out = new StringBuilder("§6Território§r (centro, raio; ⚠ = terras de povos diferentes se encostam)");
        int disputes = 0;
        for (Settlement s : all) {
            String civ = sim.diplomacyService().civOf(s).map(Key::path).orElse("sem povo");
            out.append(String.format(Locale.ROOT, "\n %s [%s] em %.0f %.0f, raio %d", s.name(), civ, s.center().x(), s.center().z(), s.radius()));
            for (Settlement o : all) {
                if (o == s || !o.center().dimension().equals(s.center().dimension())) continue;
                var a = sim.diplomacyService().civOf(s);
                var b = sim.diplomacyService().civOf(o);
                if (a.isEmpty() || b.isEmpty() || a.equals(b)) continue;
                double d = s.center().horizontalDistance(o.center());
                if (d < s.radius() + o.radius() + 16) {
                    out.append(String.format(Locale.ROOT, "  ⚠ %s a %.0f blocos", o.name(), d));
                    disputes++;
                }
            }
        }
        c.getSource().sendSystemMessage(Component.literal(out.toString()));
        return disputes;
    }

    private static int prices(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        Settlement s = here(c, sim);
        var prices = sim.caravans().prices();
        Map<Key, Integer> want = sim.demandOf(s);
        StringBuilder out = new StringBuilder("§6Preços em " + s.name() + "§r (pontos por item; o que falta fica caro):");
        var keys = new java.util.TreeSet<Key>(s.stockpile().items());
        keys.addAll(want.keySet());
        for (Key k : keys) {
            int have = s.stockpile().count(k);
            out.append(String.format(Locale.ROOT, "\n %s: %.2f (tem %d, falta %d)", k, prices.price(k, have, have + want.getOrDefault(k, 0)),
                    have, want.getOrDefault(k, 0)));
        }
        c.getSource().sendSystemMessage(Component.literal(out.toString()));
        return keys.size();
    }

    private static int diplomacy(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        WorldSim sim = sim();
        var civs = new java.util.TreeSet<Key>();
        for (Settlement s : sim.communities().settlements()) sim.diplomacyService().civOf(s).ifPresent(civs::add);
        var list = new java.util.ArrayList<>(civs);
        c.getSource().sendSystemMessage(Component.literal("§6Diplomacia§r (intensidade " + sim.diplomacyService().config().intensity() + ")"));
        for (int i = 0; i < list.size(); i++) {
            for (int j = i + 1; j < list.size(); j++) {
                Key a = list.get(i), b = list.get(j);
                var r = sim.diplomacy().get(a, b, sim.definitions());
                RelationsBook.Bond bond = sim.diplomacyService().book().find(a, b).orElse(null);
                String extra = bond == null ? "" : String.format(Locale.ROOT, " · tensão %.0f · cansaço %.0f/%.0f%s%s",
                        bond.tension(), bond.weariness(a), bond.weariness(b),
                        r.status() == DiplomaticStatus.WAR ? " · motivo: " + bond.warMotive().map(m -> m.label).orElse("?")
                                + " (declarada por " + bond.warBy().map(Key::path).orElse("?") + ")" : "",
                        bond.grievances().isEmpty() ? "" : " · queixas: " + bond.grievances().stream()
                                .map(g -> g.by().path() + "→" + g.motive().label + String.format(Locale.ROOT, "(%.0f)", g.weight())).toList());
                c.getSource().sendSystemMessage(Component.literal(String.format(Locale.ROOT, "%s × %s: %s (relação %.0f)%s",
                        a.path(), b.path(), r.status(), r.score(), extra)));
            }
        }
        return list.size();
    }
}
