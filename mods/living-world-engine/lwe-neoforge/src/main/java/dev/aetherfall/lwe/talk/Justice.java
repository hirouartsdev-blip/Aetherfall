package dev.aetherfall.lwe.talk;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.justice.Fine;
import dev.aetherfall.lwe.sim.justice.JusticeBook;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Lado do jogo das multas: o guarda vai até quem fez mal à vila e cobra (com as opções Pagar,
 * Pechinchar, Vou buscar e Recusar no chat); fora da lei é atacado pelos guardas da vila; e os
 * guardas mandados à casa do jogador andam até ele e cobram ali, falando à moda antiga.
 */
public final class Justice {
    /** Valor de cada coisa em esmeraldas, para pechinchar. */
    static final Map<String, Float> VALUES = new LinkedHashMap<>();
    static {
        VALUES.put("minecraft:emerald_block", 9f);
        VALUES.put("minecraft:diamond", 2f);
        VALUES.put("minecraft:diamond_block", 18f);
        VALUES.put("minecraft:netherite_ingot", 10f);
        VALUES.put("minecraft:netherite_scrap", 2.5f);
        VALUES.put("minecraft:gold_ingot", 0.5f);
        VALUES.put("minecraft:gold_block", 4.5f);
        VALUES.put("minecraft:raw_gold", 0.4f);
        VALUES.put("minecraft:iron_ingot", 0.2f);
        VALUES.put("minecraft:iron_block", 1.8f);
        VALUES.put("minecraft:raw_iron", 0.15f);
        VALUES.put("minecraft:golden_apple", 2f);
        VALUES.put("minecraft:enchanted_golden_apple", 20f);
        VALUES.put("minecraft:lapis_lazuli", 0.1f);
        VALUES.put("minecraft:amethyst_shard", 0.1f);
        VALUES.put("minecraft:ender_pearl", 0.5f);
        VALUES.put("minecraft:blaze_rod", 0.5f);
        VALUES.put("minecraft:saddle", 1f);
        VALUES.put("minecraft:name_tag", 1f);
        VALUES.put("minecraft:leather", 0.1f);
        VALUES.put("minecraft:copper_ingot", 0.05f);
    }
    /** O que a vila está precisando vale um pouco também. */
    static final float DEMANDED_VALUE = 0.08f;
    /** Pechinchando, o guarda aceita bens por menos do que valem. */
    static final float BARTER_RATE = 0.8f;

    /** Guarda indo cobrar: jogador → (guarda, desde quando). */
    private static final Map<UUID, Object[]> approaching = new HashMap<>();
    /** Última cobrança mostrada (vila|jogador) e último grito de "fora da lei". */
    private static final Map<String, Long> lastShown = new HashMap<>();
    /** Visitas na porta em que os guardas já falaram. */
    private static final Set<UUID> spoke = new HashSet<>();
    /** Desde quando os guardas estão com corpo perto do jogador, na porta. */
    private static final Map<UUID, Long> doorSince = new HashMap<>();
    /** Quando os guardas começaram a ir embora da porta. */
    private static final Map<UUID, Long> leaving = new HashMap<>();

    private Justice() {}

    static WorldSim sim() {
        return LweServer.get().flatMap(LweServer::sim).orElse(null);
    }

    static boolean isGuard(Persona p) {
        return p.profession().filter(k -> k.path().equals("guard") || k.path().equals("soldier") || k.path().equals("champion")).isPresent();
    }

    static String leaderName(WorldSim sim, Settlement s) {
        return sim.leaders().leaderOf(s).map(Persona::name).orElse("nosso conselho");
    }

    // ------------------------------------------------------------------ na vila

    /** Um morador com rancor gritou: um guarda vem cobrar, se houver motivo. */
    static void summon(WorldSim sim, ServerPlayer player, Settlement s) {
        if (approaching.containsKey(player.getUUID())) return;
        long now = player.server.overworld().getGameTime();
        if (sim.justice().grievance(s, player.getUUID(), now).isEmpty() && sim.justice().book().open(s.id(), player.getUUID()).isEmpty()) return;
        CivilianBody guard = nearestGuard(sim, player, s, 48);
        if (guard == null) return;
        approaching.put(player.getUUID(), new Object[]{guard, now, s.id()});
    }

    public static void tick(MinecraftServer server) {
        WorldSim sim = sim();
        if (sim == null) return;
        long now = server.overworld().getGameTime();
        if (server.getTickCount() % 20 == 0) {
            approach(sim, server, now);
            doors(sim, server, now);
        }
        if (server.getTickCount() % 40 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || player.isCreative()) continue;
            Settlement s = Requests.settlementAt(sim, player).orElse(null);
            if (s == null) continue;
            String key = s.id() + "|" + player.getUUID();
            if (sim.justice().outlaw(s.id(), player.getUUID())) {
                outlawSeen(sim, player, s, key, now);
                continue;
            }
            Optional<Fine> open = sim.justice().book().open(s.id(), player.getUUID());
            boolean owes = open.isPresent() || sim.justice().grievance(s, player.getUUID(), now).isPresent();
            Long shown = lastShown.get(key);
            if (owes && (shown == null || now - shown > 5 * 60 * 20)) summon(sim, player, s);
        }
    }

    /** O guarda anda até o jogador; perto, cobra. */
    private static void approach(WorldSim sim, MinecraftServer server, long now) {
        for (var it = approaching.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
            CivilianBody guard = (CivilianBody) e.getValue()[0];
            long since = (Long) e.getValue()[1];
            Settlement s = sim.communities().settlement((UUID) e.getValue()[2]).orElse(null);
            if (player == null || s == null || guard.isRemoved() || !guard.isAlive() || guard.level() != player.level()) {
                if (!guard.isRemoved()) guard.setDuty(null, null);
                it.remove();
                continue;
            }
            boolean close = guard.distanceToSqr(player) < 16;
            if (!close && now - since < 30 * 20) {
                guard.setDutyWalk(player.position(), player.getEyePosition());
                continue;
            }
            guard.setDuty(null, null);
            guard.getLookControl().setLookAt(player);
            it.remove();
            Persona gp = guard.persona().orElse(null);
            if (gp == null) continue;
            Fine f = sim.justice().demand(s, player.getUUID(), player.getGameProfile().getName(), now).orElse(null);
            if (f == null) continue;
            lastShown.put(s.id() + "|" + player.getUUID(), now);
            // Na tela de conversa: o guarda que veio cobrar aparece ali, ao vivo.
            DialoguePage.begin(player, guard.getId(), gp.name()).ifPresent(b -> b.subtitle(Talk.subtitle(sim, gp, Optional.of(s)))
                    .mood("Cobrança", 0xFFB03A2E));
            Talk.say(player, gp, (close ? "" : "Ei! ") + scene(sim, gp, player, s, f).line("fine_village",
                    "Alto lá, {nome}! {vila} tem uma queixa contra {o_tratamento}: {motivo}. Pela lei de {lider}, deve pagar multa de {valor} esmeraldas."));
            options(player, f, false);
            DialoguePage.finish(player);
        }
    }

    private static void outlawSeen(WorldSim sim, ServerPlayer player, Settlement s, String key, long now) {
        CivilianBody guard = nearestGuard(sim, player, s, 24);
        if (guard == null) return;
        Long shown = lastShown.get(key);
        if (shown == null || now - shown > 60 * 20) {
            lastShown.put(key, now);
            Fine f = sim.justice().book().open(s.id(), player.getUUID()).orElse(null);
            guard.persona().ifPresent(gp -> {
                Talk.say(player, gp, Component.literal("É o fora da lei " + player.getGameProfile().getName() + "! Prendam-no!")
                        .withStyle(ChatFormatting.RED));
                if (f != null) {
                    MutableComponent m = Component.literal("(Ainda dá para pagar a multa de " + f.remaining() + " esmeraldas: ");
                    m.append(Talk.button("Pagar", "/multa pagar " + f.number(), "Pagar com esmeraldas")).append(" ")
                            .append(Talk.button("Pechinchar", "/multa pechinchar " + f.number(), "Oferecer outras coisas de valor")).append(")");
                    Talk.send(player, m);
                }
            });
        }
        for (CivilianBody g : player.level().getEntitiesOfClass(CivilianBody.class, player.getBoundingBox().inflate(24),
                b -> b.isAlive() && b.isFighter() && b.persona().flatMap(Persona::home).filter(s.id()::equals).isPresent())) {
            if (g.getTarget() != player) g.engage(player);
        }
    }

    static Dialogue.Scene scene(WorldSim sim, Persona speaker, ServerPlayer player, Settlement s, Fine f) {
        return new Dialogue.Scene(sim, speaker, player, Optional.of(s)).mood("known")
                .var("motivo", f.reason()).var("valor", String.valueOf(f.remaining()));
    }

    static CivilianBody nearestGuard(WorldSim sim, ServerPlayer player, Settlement s, double radius) {
        CivilianBody best = null;
        double bestD = Double.MAX_VALUE;
        for (CivilianBody b : player.level().getEntitiesOfClass(CivilianBody.class, player.getBoundingBox().inflate(radius))) {
            if (!b.isAlive() || !b.isFighter() || b.isLookout() || b.onDuty()) continue;
            Persona p = b.persona().orElse(null);
            if (p == null || p.home().filter(s.id()::equals).isEmpty() || !isGuard(p)) continue;
            double d = b.distanceToSqr(player);
            if (d < bestD) {
                best = b;
                bestD = d;
            }
        }
        return best;
    }

    /** As quatro opções da cobrança. */
    static void options(ServerPlayer player, Fine f, boolean atDoor) {
        MutableComponent m = Component.literal("  ");
        m.append(Talk.button("Pagar " + f.remaining() + " esmeraldas", "/multa pagar " + f.number(), "Pagar a multa com esmeraldas")).append(" ");
        m.append(Talk.button("Pechinchar", "/multa pechinchar " + f.number(), "Tentar baixar o valor e pagar com outras coisas de valor")).append(" ");
        if (f.state() == Fine.State.DEMANDED || f.state() == Fine.State.REFUSED && atDoor)
            m.append(Talk.button("Vou buscar", "/multa buscar " + f.number(), "Prometer levar as esmeraldas até a vila em 1 dia")).append(" ");
        m.append(Component.literal("[Recusar]").withStyle(s -> s.withColor(ChatFormatting.RED).withBold(true)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, "/multa recusar " + f.number()))
                .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
                        Component.literal("Recusar: os guardas desta vila vão te tratar como fora da lei")))));
        Talk.send(player, m);
    }

    // ------------------------------------------------------------------ na porta de casa

    private static void doors(WorldSim sim, MinecraftServer server, long now) {
        var em = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (em == null) return;
        for (JusticeBook.Visit v : List.copyOf(sim.justice().book().visits())) {
            Fine f = sim.justice().book().get(v.fine()).orElse(null);
            if (v.phase() == JusticeBook.Visit.Phase.RETURNING) {
                walkAway(sim, em, v, now);
                continue;
            }
            if (v.phase() != JusticeBook.Visit.Phase.AT_DOOR || f == null) continue;
            ServerPlayer player = findPlayer(server, f.player());
            if (player == null || !DimensionKeys.dimension(player.level()).equals(v.target().dimension())) continue;
            if (player.position().distanceTo(new Vec3(v.target().x(), player.getY(), v.target().z())) > 96) continue;
            Settlement s = sim.communities().settlement(v.settlement()).orElse(null);
            if (s == null) continue;
            List<PersonaBody> bodies = v.guards().stream().map(em::body).flatMap(Optional::stream).toList();
            if (bodies.isEmpty()) continue; // a passada do corpo cria quando o jogador chegar perto
            boolean near = false;
            for (int i = 0; i < bodies.size(); i++) {
                PersonaBody b = bodies.get(i);
                if (b instanceof CivilianBody c) {
                    Vec3 side = player.position().add(i == 0 ? 2 : -2, 0, 2);
                    if (c.distanceToSqr(player) > 9) c.setDutyWalk(side, player.getEyePosition());
                    else c.getLookControl().setLookAt(player);
                }
                if (b.distanceToSqr(player) < 64) near = true;
            }
            // Preso no caminho (cerca, rio): depois de 30 s chamam de onde estão.
            long seenAt = doorSince.computeIfAbsent(f.id(), k -> now);
            if (!near && now - seenAt > 30 * 20 && bodies.get(0).distanceToSqr(player) < 32 * 32) near = true;
            if (near && spoke.add(f.id())) {
                Persona speaker = bodies.get(0).personaId().flatMap(sim.personas()::get).orElse(null);
                if (speaker == null) continue;
                DialoguePage.begin(player, bodies.get(0).getId(), speaker.name()).ifPresent(b -> b
                        .subtitle("Guardas de " + s.name() + " · na porta da sua casa").mood("Cobrança", 0xFFB03A2E));
                Talk.say(player, speaker, scene(sim, speaker, player, s, f).line("fine_door",
                        "Salve, {nome}. Viemos de {vila}, por ordem de {lider}. Recebemos denúncia de que {o_tratamento} {motivo}. "
                                + "Por isso, {lider} lhe impõe multa de {valor} esmeraldas."));
                options(player, f, true);
                DialoguePage.finish(player);
            }
        }
    }

    /** O jogador pelo UUID, em qualquer mundo (também acha jogadores de teste). */
    static ServerPlayer findPlayer(MinecraftServer server, UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p != null) return p;
        for (ServerLevel l : server.getAllLevels()) {
            var e = l.getPlayerByUUID(id);
            if (e instanceof ServerPlayer sp) return sp;
        }
        return null;
    }

    /** Depois da conversa na porta: os guardas viram as costas e vão embora andando. */
    private static void walkAway(WorldSim sim, dev.aetherfall.lwe.embodiment.EmbodimentManager em, JusticeBook.Visit v, long now) {
        Settlement s = sim.communities().settlement(v.settlement()).orElse(null);
        for (UUID g : v.guards()) {
            PersonaBody b = em.body(g).orElse(null);
            if (b == null) continue;
            long since = leaving.computeIfAbsent(g, k -> now);
            Persona p = sim.personas().get(g).orElse(null);
            Vec3 away = s == null ? b.position() : b.position().add(new Vec3(s.center().x() - b.getX(), 0, s.center().z() - b.getZ()).normalize().scale(16));
            if (b instanceof CivilianBody c) c.setDutyWalk(away, null);
            var nearest = b.level().getNearestPlayer(b, 64);
            if (now - since > 30 * 20 || nearest == null) {
                if (b instanceof CivilianBody c) c.setDuty(null, null);
                b.discard();
                leaving.remove(g);
                // Seguem viagem em números (sem corpo perto do jogador).
                if (p != null && s != null) sim.movePersona(p, s.center());
            }
        }
    }

    // ------------------------------------------------------------------ /multa

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("multa").executes(Justice::list)
                .then(Commands.literal("pagar").then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> pay(c, n(c)))))
                .then(Commands.literal("pechinchar").then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> haggle(c, n(c)))))
                .then(Commands.literal("dar").then(Commands.argument("n", IntegerArgumentType.integer(1))
                        .then(Commands.argument("item", StringArgumentType.greedyString()).executes(c -> give(c, n(c), StringArgumentType.getString(c, "item"))))))
                .then(Commands.literal("buscar").then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> promise(c, n(c)))))
                .then(Commands.literal("recusar").then(Commands.argument("n", IntegerArgumentType.integer(1)).executes(c -> refuse(c, n(c))))));
        d.register(Commands.literal("vila").executes(Justice::villageStatus)
                .then(Commands.literal("morar").executes(Justice::settleHere))
                .then(Commands.literal("sair").executes(Justice::leaveVillage))
                .then(Commands.literal("tratamento").then(Commands.argument("forma", StringArgumentType.word())
                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("senhor", "senhora", "nome"), b))
                        .executes(c -> address(c, StringArgumentType.getString(c, "forma"))))));
    }

    // ------------------------------------------------------------------ /vila (jogador morador, 5.4)

    private static int villageStatus(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = sim();
        if (sim == null) return 0;
        var home = sim.justice().book().homeOf(player.getUUID()).flatMap(sim.communities()::settlement);
        Talk.send(player, Component.literal(home.map(s -> "Você mora em " + s.name() + ".")
                .orElse("Você não mora em nenhuma vila. Ponha sua cama dentro de uma vila e use /vila morar.")));
        return home.isPresent() ? 1 : 0;
    }

    private static int settleHere(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = sim();
        if (sim == null) return 0;
        Settlement s = Requests.settlementAt(sim, player).orElse(null);
        if (s == null) {
            Talk.send(player, Component.literal("Você precisa estar dentro de uma vila.").withStyle(ChatFormatting.RED));
            return 0;
        }
        var bed = player.getRespawnPosition();
        boolean inside = bed != null && player.getRespawnDimension() == player.level().dimension()
                && s.center().horizontalDistance(DimensionKeys.location(player.level(), Vec3.atCenterOf(bed))) <= s.radius() + 8;
        if (!inside) {
            Talk.send(player, Component.literal("Para morar em " + s.name() + ", durma numa cama sua dentro da vila primeiro.")
                    .withStyle(ChatFormatting.RED));
            return 0;
        }
        long now = player.server.overworld().getGameTime();
        Optional<String> why = sim.justice().settle(s, player.getUUID(), player.getGameProfile().getName(), now);
        if (why.isPresent()) {
            Talk.send(player, Component.literal(why.get()).withStyle(ChatFormatting.RED));
            return 0;
        }
        Talk.send(player, Component.literal("Agora você mora em " + s.name() + ". Os vizinhos vão te tratar como um deles.")
                .withStyle(ChatFormatting.GREEN));
        return 1;
    }

    /** Como os NPCs chamam o jogador: "senhor" (padrão), "senhora" ou só pelo nome. */
    private static int address(CommandContext<CommandSourceStack> c, String form) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = sim();
        if (sim == null) return 0;
        dev.aetherfall.lwe.sim.talk.PlayerBook.Address a = switch (form.toLowerCase(java.util.Locale.ROOT)) {
            case "senhora" -> dev.aetherfall.lwe.sim.talk.PlayerBook.Address.SENHORA;
            case "nome" -> dev.aetherfall.lwe.sim.talk.PlayerBook.Address.NOME;
            default -> dev.aetherfall.lwe.sim.talk.PlayerBook.Address.SENHOR;
        };
        sim.data().players().setAddress(player.getUUID(), a);
        Talk.send(player, Component.literal("Os moradores vão chamar você de " + switch (a) {
            case SENHOR -> "\"senhor\"";
            case SENHORA -> "\"senhora\"";
            case NOME -> "pelo seu nome";
        } + ".").withStyle(ChatFormatting.GREEN));
        return 1;
    }

    private static int leaveVillage(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = sim();
        if (sim == null) return 0;
        var home = sim.justice().book().homeOf(player.getUUID()).flatMap(sim.communities()::settlement).orElse(null);
        if (home == null) return 0;
        sim.justice().leave(home, player.getUUID(), player.getGameProfile().getName(), player.server.overworld().getGameTime());
        Talk.send(player, Component.literal("Você deixou de morar em " + home.name() + "."));
        return 1;
    }

    private static int n(CommandContext<CommandSourceStack> c) {
        return IntegerArgumentType.getInteger(c, "n");
    }

    /** Multa aberta do jogador e alguém daquela vila perto dele (para receber). */
    private record Ctx(WorldSim sim, ServerPlayer player, Fine fine, Settlement s, Persona collector, long now) {}

    private static Optional<Ctx> ctx(CommandContext<CommandSourceStack> c, int number) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = sim();
        if (sim == null) return Optional.empty();
        Fine f = sim.justice().book().byNumber(number).filter(x -> x.player().equals(player.getUUID()) && x.state().open()).orElse(null);
        if (f == null) {
            Talk.send(player, Component.literal("Você não tem essa multa em aberto.").withStyle(ChatFormatting.RED));
            return Optional.empty();
        }
        Settlement s = sim.communities().settlement(f.settlement()).orElse(null);
        if (s == null) return Optional.empty();
        Persona collector = null;
        for (PersonaBody b : player.level().getEntitiesOfClass(PersonaBody.class, player.getBoundingBox().inflate(10))) {
            Persona p = b.personaId().flatMap(sim.personas()::get).filter(Persona::alive).orElse(null);
            if (p != null && p.home().filter(s.id()::equals).isPresent()) {
                if (collector == null || isGuard(p)) collector = p;
            }
        }
        if (collector == null) {
            Talk.send(player, Component.literal("Ninguém de " + s.name() + " está perto para receber. Vá até a vila.")
                    .withStyle(ChatFormatting.RED));
            return Optional.empty();
        }
        return Optional.of(new Ctx(sim, player, f, s, collector, player.server.overworld().getGameTime()));
    }

    private static int list(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = sim();
        if (sim == null) return 0;
        var mine = sim.justice().book().openOf(player.getUUID());
        if (mine.isEmpty()) Talk.send(player, Component.literal("Você não deve nada a ninguém.").withStyle(ChatFormatting.GRAY));
        for (Fine f : mine) {
            String place = sim.communities().settlement(f.settlement()).map(Settlement::name).orElse("?");
            String st = switch (f.state()) {
                case DEMANDED -> "cobrada";
                case PROMISED -> "prometeu pagar";
                case REFUSED -> "FORA DA LEI";
                case PAID -> "paga";
            };
            Talk.send(player, Component.literal(" Multa nº" + f.number() + " de " + place + ": " + f.remaining()
                    + " esmeraldas (" + st + ") — " + f.reason()));
        }
        return mine.size();
    }

    private static int pay(CommandContext<CommandSourceStack> c, int number) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Ctx x = ctx(c, number).orElse(null);
        if (x == null) return 0;
        int want = x.fine().remaining();
        int took = takeItems(x.player(), Key.of("minecraft", "emerald"), want);
        if (took == 0) {
            Talk.say(x.player(), x.collector(), "Não vejo esmeralda nenhuma com o senhor. Pechinche, então, ou vá buscar.");
            options(x.player(), x.fine(), false);
            return 0;
        }
        x.sim().stockIn(x.s(), Key.of("minecraft", "emerald"), took, StockReason.TRADED, x.now());
        settled(x, x.sim().justice().pay(x.fine(), took, x.now()));
        return 1;
    }

    private static void settled(Ctx x, boolean done) {
        if (done) {
            Talk.say(x.player(), x.collector(), scene(x.sim(), x.collector(), x.player(), x.s(), x.fine()).line("fine_paid",
                    "Está quitado. {vila} perdoa {o_tratamento}, {nome}. Que não se repita."));
            spoke.remove(x.fine().id());
        } else {
            Talk.say(x.player(), x.collector(), "Recebido. Ainda faltam " + x.fine().remaining() + " esmeraldas.");
            options(x.player(), x.fine(), false);
        }
    }

    private static int haggle(CommandContext<CommandSourceStack> c, int number) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Ctx x = ctx(c, number).orElse(null);
        if (x == null) return 0;
        if (!x.fine().haggled()) {
            int before = x.fine().amount();
            boolean ok = x.sim().justice().haggle(x.fine(), x.collector(), x.now());
            Talk.say(x.player(), x.collector(), scene(x.sim(), x.collector(), x.player(), x.s(), x.fine())
                    .line(ok ? "haggle_ok" : "haggle_no", ok ? "Está bem: {valor} esmeraldas." : "A lei é a lei: {valor} esmeraldas.")
                    + (ok ? " (era " + before + ")" : ""));
        }
        // O que o jogador tem de valor para oferecer.
        Map<Key, Integer> have = new LinkedHashMap<>();
        for (ItemStack st : x.player().getInventory().items) {
            if (st.isEmpty()) continue;
            Key k = Requests.keyOf(st);
            if (value(x.sim(), x.s(), k) > 0) have.merge(k, st.getCount(), Integer::sum);
        }
        if (have.isEmpty()) {
            Talk.say(x.player(), x.collector(), "E com o quê pagaria? Não traz nada de valor. Vá buscar e volte.");
            return 0;
        }
        Talk.say(x.player(), x.collector(), "Sem esmeraldas? Aceito outras coisas de valor, pelo preço justo:");
        for (Map.Entry<Key, Integer> e : have.entrySet()) {
            float v = value(x.sim(), x.s(), e.getKey());
            int needed = Math.min(e.getValue(), (int) Math.ceil(x.fine().remaining() / v));
            float total = needed * v;
            Talk.send(x.player(), Component.literal("  ").append(Talk.button("Dar " + needed + "× ", "/multa dar " + x.fine().number() + " " + e.getKey(),
                            "Abate " + String.format(java.util.Locale.ROOT, "%.1f", total) + " esmeraldas da multa").append(Talk.itemName(e.getKey())))
                    .append(Component.literal(" (vale " + String.format(java.util.Locale.ROOT, "%.1f", total) + ")").withStyle(ChatFormatting.GRAY)));
        }
        return 1;
    }

    /** Valor de um item para a multa (já com o desconto de quem paga em bens). */
    static float value(WorldSim sim, Settlement s, Key k) {
        if (k.toString().equals("minecraft:emerald")) return 0;
        Float v = VALUES.get(k.toString());
        if (v != null) return v * BARTER_RATE;
        if (sim.demandOf(s).containsKey(k)) return DEMANDED_VALUE * BARTER_RATE;
        return 0;
    }

    private static int give(CommandContext<CommandSourceStack> c, int number, String item) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Ctx x = ctx(c, number).orElse(null);
        if (x == null) return 0;
        Key k;
        try {
            k = Key.parse(item.trim());
        } catch (IllegalArgumentException e) {
            return 0;
        }
        float v = value(x.sim(), x.s(), k);
        if (v <= 0) {
            Talk.say(x.player(), x.collector(), "Isso não me serve.");
            return 0;
        }
        int needed = (int) Math.ceil(x.fine().remaining() / v);
        int took = takeItems(x.player(), k, needed);
        if (took == 0) return 0;
        x.sim().stockIn(x.s(), k, took, StockReason.TRADED, x.now());
        settled(x, x.sim().justice().pay(x.fine(), took * v, x.now()));
        return 1;
    }

    private static int promise(CommandContext<CommandSourceStack> c, int number) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Ctx x = ctx(c, number).orElse(null);
        if (x == null) return 0;
        boolean atDoor = x.sim().justice().book().visit(x.fine().id()).isPresent();
        if (x.fine().state() == Fine.State.REFUSED && !atDoor) {
            Talk.say(x.player(), x.collector(), "Promessas já não valem. Pague agora.");
            return 0;
        }
        if (x.fine().state() == Fine.State.REFUSED) x.sim().justice().reopen(x.fine());
        x.sim().justice().promise(x.fine(), x.now());
        x.sim().justice().sendHome(x.fine().id(), x.now());
        Talk.say(x.player(), x.collector(), scene(x.sim(), x.collector(), x.player(), x.s(), x.fine()).line("fine_promise",
                "Pois bem. Tem até amanhã para levar as {valor} esmeraldas a {vila}."));
        return 1;
    }

    private static int refuse(CommandContext<CommandSourceStack> c, int number) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        Ctx x = ctx(c, number).orElse(null);
        if (x == null) return 0;
        boolean atDoor = x.sim().justice().book().visit(x.fine().id()).isPresent();
        x.sim().justice().refuse(x.fine(), x.now(), "recusou");
        if (atDoor) {
            x.sim().justice().sendHome(x.fine().id(), x.now());
            Talk.say(x.player(), x.collector(), scene(x.sim(), x.collector(), x.player(), x.s(), x.fine()).line("fine_refused_door",
                    "Que assim seja. Em {vila}, {o_tratamento} será tratado como fora da lei."));
        } else {
            Talk.say(x.player(), x.collector(), Component.literal(scene(x.sim(), x.collector(), x.player(), x.s(), x.fine())
                    .line("fine_refused", "Então {o_tratamento} é um fora da lei em {vila}. Guardas!")).withStyle(ChatFormatting.RED));
            for (CivilianBody g : x.player().level().getEntitiesOfClass(CivilianBody.class, x.player().getBoundingBox().inflate(24),
                    b -> b.isAlive() && b.isFighter() && b.persona().flatMap(Persona::home).filter(x.s().id()::equals).isPresent())) {
                g.engage(x.player());
            }
        }
        return 1;
    }

    /** Tira até {@code max} itens do inventário; devolve quantos tirou. */
    static int takeItems(ServerPlayer player, Key k, int max) {
        int took = 0;
        var inv = player.getInventory();
        for (int i = 0; i < inv.items.size() && took < max; i++) {
            ItemStack st = inv.items.get(i);
            if (st.isEmpty() || !Requests.keyOf(st).equals(k)) continue;
            int t = Math.min(max - took, st.getCount());
            st.shrink(t);
            took += t;
        }
        return took;
    }

    /** Para os testes: os guardas já falaram com o jogador nesta visita? */
    static boolean spokeAtDoor(UUID fine) {
        return spoke.contains(fine);
    }

    static boolean approachingPlayer(UUID player) {
        return approaching.containsKey(player);
    }

    public static void clear() {
        approaching.clear();
        lastShown.clear();
        spoke.clear();
        leaving.clear();
        doorSince.clear();
    }
}
