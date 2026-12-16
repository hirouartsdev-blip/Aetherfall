package dev.aetherfall.lwe.goblin;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.sim.goblin.GoblinParty;
import dev.aetherfall.lwe.sim.goblin.HomeClues;
import dev.aetherfall.lwe.sim.goblin.PrankService;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.UUID;

/**
 * {@code /lwe goblins} (só operador). Nada aqui estraga a casa de ninguém: a festa e a travessura não quebram, não
 * queimam e não levam nada.
 * <ul>
 *   <li>{@code target <jogador>} / {@code target clear} — escolhe ou tira o único alvo;</li>
 *   <li>{@code party <jogador>} — festa agora (o grupo sai direto, sem batedor); {@code party stop} — vão embora a pé;</li>
 *   <li>{@code prank <jogador>} — travessura curta na porta (bater, abrir a porta, rir e fugir);</li>
 *   <li>{@code status} — alvo, pistas da casa, festa, porteiro e onde cada Goblin está;</li>
 *   <li>{@code clue <jogador>} — (teste) conta a posição do jogador como cama, baú e bancada: vira casa na hora.</li>
 * </ul>
 */
public final class GoblinCommands {
    private GoblinCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("lwe").requires(s -> s.hasPermission(2)).then(Commands.literal("goblins")
                .then(Commands.literal("status").executes(GoblinCommands::status))
                .then(Commands.literal("target")
                        .then(Commands.literal("clear").executes(c -> reply(c, svc(c).clearTarget(now(c)))))
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            return reply(c, svc(c).setTarget(p.getUUID(), p.getGameProfile().getName(), true, now(c)));
                        })))
                .then(Commands.literal("party")
                        .then(Commands.literal("stop").executes(c -> reply(c, svc(c).stop(now(c)))))
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> start(c, GoblinParty.Kind.PARTY))))
                .then(Commands.literal("prank")
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> start(c, GoblinParty.Kind.PRANK))))
                .then(Commands.literal("clue")
                        .then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                            ServerPlayer p = EntityArgument.getPlayer(c, "player");
                            var at = DimensionKeys.location(p.level(), p.position());
                            long t = now(c);
                            for (HomeClues.Kind k : new HomeClues.Kind[] {HomeClues.Kind.BED, HomeClues.Kind.BED, HomeClues.Kind.CHEST, HomeClues.Kind.STATION})
                                svc(c).clue(p.getUUID(), at, k, t);
                            c.getSource().sendSuccess(() -> Component.literal("Pistas de casa (teste) postas onde " + p.getGameProfile().getName() + " está"), true);
                            return 1;
                        })))));
    }

    private static int start(CommandContext<CommandSourceStack> c, GoblinParty.Kind kind) throws CommandSyntaxException {
        ServerPlayer p = EntityArgument.getPlayer(c, "player");
        return reply(c, svc(c).start(p.getUUID(), p.getGameProfile().getName(), true, kind, true, now(c)));
    }

    private static int status(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        PrankService s = svc(c);
        var src = c.getSource();
        long now = now(c);
        var b = s.book();
        src.sendSuccess(() -> Component.literal("— Travessuras dos Goblins —" + (s.config().enabled() ? "" : " (DESLIGADAS na config)")), false);
        src.sendSuccess(() -> Component.literal("Alvo: " + b.target().map(t -> (t.name().isEmpty() ? t.player().toString() : t.name())
                + " (" + (t.origin().name().equals("ADMIN") ? "escolhido por admin" : "escolhido pelos Goblins") + ", "
                + (t.state().name().equals("ACTIVE") ? "online" : "offline: pausado") + ")").orElse("nenhum")), false);
        b.target().ifPresent(t -> {
            var spot = b.cluesIfAny(t.player()).flatMap(h -> h.best(now));
            src.sendSuccess(() -> Component.literal(spot.map(h -> String.format(Locale.ROOT,
                    "Casa: %s em %d %d %d (certeza %d%%; cama %.1f, baú %.1f, bancada %.1f, porta %.1f, parado %.1f)",
                    h.confident() ? "achada" : "ainda não", (int) h.anchor().x(), (int) h.anchor().y(), (int) h.anchor().z(),
                    Math.round(h.confidence() * 100), h.of(HomeClues.Kind.BED), h.of(HomeClues.Kind.CHEST), h.of(HomeClues.Kind.STATION),
                    h.of(HomeClues.Kind.DOOR), h.of(HomeClues.Kind.LINGER))).orElse("Casa: nenhuma pista ainda")), false);
            b.lastParty(t.player()).ifPresent(l -> src.sendSuccess(() -> Component.literal("Última festa: há " + (now - l) / 1200 + " min"), false));
        });
        var party = s.party().orElse(null);
        if (party == null) {
            src.sendSuccess(() -> Component.literal("Festa: nenhuma"), false);
            return 1;
        }
        var sim = LweServer.get().flatMap(LweServer::sim).orElseThrow();
        String home = sim.communities().settlement(party.settlement()).map(x -> x.name()).orElse("?");
        src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT, "Festa: %s, fase %s há %d s, de %s; comida %d/%d%s",
                party.kind() == GoblinParty.Kind.PARTY ? "festa" : "travessura", party.phase(), (now - party.phaseSince()) / 20, home,
                party.foodEaten(), party.foodLimit(), party.endReason().isEmpty() ? "" : "; motivo do fim: " + party.endReason())), false);
        Goblins.doorOf(party).ifPresentOrElse(d -> src.sendSuccess(() -> Component.literal("Porta: " + d.door().toShortString()
                        + ", chão de dentro: " + d.floor().size() + " blocos"), false),
                () -> src.sendSuccess(() -> Component.literal("Porta: ainda não achada (a casa precisa estar carregada)"), false));
        for (UUID id : party.members()) line(c, sim, party, id, "");
        for (UUID id : party.walkingHome()) line(c, sim, party, id, " (voltando sozinho)");
        return 1;
    }

    private static void line(CommandContext<CommandSourceStack> c, dev.aetherfall.lwe.sim.world.WorldSim sim, GoblinParty party, UUID id, String extra) {
        sim.personas().get(id).ifPresent(p -> {
            String role = party.doorman().filter(id::equals).isPresent() ? " [porteiro]" : party.scout().filter(id::equals).isPresent() ? " [batedor]" : "";
            boolean body = sim.isEmbodied(id);
            c.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT, " • %s%s%s em %d %d %d %s",
                    p.name(), role, extra, (int) p.location().x(), (int) p.location().y(), (int) p.location().z(),
                    body ? "(com corpo)" : "(em números)")), false);
        });
    }

    private static PrankService svc(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return Goblins.service().orElseThrow(() -> new com.mojang.brigadier.exceptions.SimpleCommandExceptionType(
                Component.literal("A simulação não está ativa (veja /lwe diag)")).create());
    }

    private static long now(CommandContext<CommandSourceStack> c) {
        return c.getSource().getServer().overworld().getGameTime();
    }

    private static int reply(CommandContext<CommandSourceStack> c, PrankService.Result r) {
        if (r.ok()) c.getSource().sendSuccess(() -> Component.literal(r.message()), true);
        else c.getSource().sendFailure(Component.literal(r.message()));
        return r.ok() ? 1 : 0;
    }
}
