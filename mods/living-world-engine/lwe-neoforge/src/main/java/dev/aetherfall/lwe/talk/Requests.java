package dev.aetherfall.lwe.talk;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.PersonaBody;
import dev.aetherfall.lwe.life.ItemCatalogs;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.request.Request;
import dev.aetherfall.lwe.sim.request.RequestService;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lado do jogo dos pedidos: entregar e receber na conversa, ver monstros rondando a vila (vira
 * pedido), contar os abates do jogador e o comando {@code /pedidos}.
 */
public final class Requests {
    /** De quanto em quanto tempo olha se há monstros rondando as vilas com jogador perto. */
    static final int WATCH_EVERY = 100;
    /** Raio máximo procurado em volta do centro (limita o custo). */
    static final int WATCH_RADIUS_MAX = 80;

    /** Monstros vistos na olhada anterior, por povoado (só vira pedido se continuarem lá). */
    private static final Map<UUID, Integer> seenBefore = new HashMap<>();

    private Requests() {}

    // ------------------------------------------------------------------ conversa

    static void handleTalk(WorldSim sim, ServerPlayer player, PersonaBody body, Persona p, Settlement home, Talk.Mood mood,
                           boolean neighbor, long now) {
        RequestService rs = sim.requests();
        String name = player.getGameProfile().getName();
        boolean talkedAboutMine = false;
        for (Request r : rs.book().acceptedBy(player.getUUID())) {
            if (!r.settlement().equals(home.id())) continue;
            talkedAboutMine = true;
            int took = 0;
            if (r.kind() == Request.Kind.BRING && r.item().isPresent()) {
                var inv = player.getInventory();
                for (int i = 0; i < inv.items.size() && r.remaining() > 0; i++) {
                    ItemStack st = inv.items.get(i);
                    if (st.isEmpty() || !keyOf(st).equals(r.item().get())) continue;
                    int t = rs.deliver(r, r.item().get(), st.getCount(), now);
                    st.shrink(t);
                    took += t;
                }
            } else if (r.kind() == Request.Kind.FOOD) {
                ItemStack st = player.getMainHandItem();
                if (!st.isEmpty()) {
                    int t = rs.deliver(r, keyOf(st), st.getCount(), now);
                    st.shrink(t);
                    took += t;
                }
            }
            if (rs.ready(r)) {
                Map<Key, Integer> paid = rs.complete(r, name, now);
                give(player, paid);
                MutableComponent msg = Component.literal(Talk.scene(sim, p, player, Optional.of(home))
                        .mood(mood.name().toLowerCase(java.util.Locale.ROOT)).line("thanks", "Muito obrigado, {nome}! A vila não vai esquecer isso."));
                if (!paid.isEmpty()) msg.append(" Tome: ").append(Talk.itemList(paid)).append(".");
                Talk.say(player, p, msg);
            } else if (took > 0) {
                Talk.say(player, p, "Obrigado! Ainda faltam " + r.remaining() + ".");
            } else {
                MutableComponent msg = Component.literal("Lembra do pedido nº" + r.number() + "? Ainda precisamos de ")
                        .append(Talk.describe(r).copy()).append(" (faltam " + r.remaining() + ").");
                if (r.kind() == Request.Kind.FOOD) msg.append(" Segure a comida na mão e fale comigo.");
                Talk.say(player, p, msg);
            }
        }
        if (talkedAboutMine) return;
        for (Request r : rs.book().activeIn(home.id())) {
            if (r.state() != Request.State.OPEN) continue;
            // Vizinho (jogador morador) ouve o pedido de qualquer um: é da vila.
            if (r.giver().equals(p.id()) || r.kind() == Request.Kind.SLAY || neighbor) {
                offer(sim, player, p, home, r, mood);
            } else {
                String giver = sim.personas().get(r.giver()).map(Persona::name).orElse("Alguém");
                Talk.say(player, p, giver + " está precisando de ajuda com uma coisa. Fale com " + giver + ".");
            }
            return;
        }
    }

    private static void offer(WorldSim sim, ServerPlayer player, Persona p, Settlement home, Request r, Talk.Mood mood) {
        String intro = Talk.scene(sim, p, player, Optional.of(home)).mood(mood.name().toLowerCase(java.util.Locale.ROOT))
                .line("offer", "Será que {o_tratamento} pode ajudar? Precisamos de");
        MutableComponent msg = Component.literal(intro + " ");
        msg.append(Talk.describe(r).copy()).append(". Em troca: ").append(Talk.reward(r)).append(". ");
        msg.append(Talk.button("Aceitar", "/pedidos aceitar " + r.number(), "Aceitar o pedido nº" + r.number()));
        Talk.say(player, p, msg);
    }

    static Key keyOf(ItemStack st) {
        return ItemCatalogs.key(BuiltInRegistries.ITEM.getKey(st.getItem()));
    }

    static void give(ServerPlayer player, Map<Key, Integer> items) {
        for (Map.Entry<Key, Integer> e : items.entrySet()) {
            var item = BuiltInRegistries.ITEM.get(ItemCatalogs.id(e.getKey()));
            int left = e.getValue();
            while (left > 0) {
                int n = Math.min(left, item.getDefaultMaxStackSize());
                ItemStack st = new ItemStack(item, n);
                if (!player.getInventory().add(st)) player.drop(st, false);
                left -= n;
            }
        }
    }

    // ------------------------------------------------------------------ monstros rondando

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % WATCH_EVERY != 0) return;
        Optional<WorldSim> simOpt = LweServer.get().flatMap(LweServer::sim);
        if (simOpt.isEmpty()) return;
        WorldSim sim = simOpt.get();
        long now = server.overworld().getGameTime();
        Map<UUID, Boolean> checked = new HashMap<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator()) continue;
            Settlement s = settlementAt(sim, player).orElse(null);
            if (s == null || checked.put(s.id(), true) != null) continue;
            watch(sim, (ServerLevel) player.level(), s, now);
        }
    }

    /** O povoado onde o jogador está (centro até o raio + 16 blocos). */
    static Optional<Settlement> settlementAt(WorldSim sim, ServerPlayer player) {
        var here = DimensionKeys.location(player.level(), player.position());
        Settlement best = null;
        double bestD = Double.MAX_VALUE;
        for (Settlement s : sim.communities().settlements()) {
            if (s.abandoned()) continue;
            double d = s.center().horizontalDistance(here);
            if (d <= s.radius() + 16 && d < bestD) {
                best = s;
                bestD = d;
            }
        }
        return Optional.ofNullable(best);
    }

    static void watch(WorldSim sim, ServerLevel level, Settlement s, long now) {
        int r = Math.min(WATCH_RADIUS_MAX, s.radius());
        var c = s.center();
        AABB box = new AABB(c.x() - r, c.y() - 24, c.z() - r, c.x() + r, c.y() + 32, c.z() + r);
        Map<EntityType<?>, Integer> count = new HashMap<>();
        for (Mob m : level.getEntitiesOfClass(Mob.class, box, m -> m instanceof Enemy && m.isAlive())) {
            count.merge(m.getType(), 1, Integer::sum);
        }
        EntityType<?> top = null;
        int n = 0;
        for (Map.Entry<EntityType<?>, Integer> e : count.entrySet()) {
            if (e.getValue() > n) {
                top = e.getKey();
                n = e.getValue();
            }
        }
        Integer before = seenBefore.put(s.id(), n);
        if (top != null) warnFriends(sim, level, s, top, n, now);
        if (top == null || n < 2 || before == null || before < 2) return;
        Key type = DimensionKeys.key(BuiltInRegistries.ENTITY_TYPE.getKey(top));
        String what = top.getDescription().getString();
        Optional<Request> made = sim.requests().offerSlay(s, type, what, n, c, now);
        if (made.isEmpty()) return;
        Persona giver = sim.personas().get(made.get().giver()).orElse(null);
        if (giver == null) return;
        for (ServerPlayer pl : level.players()) {
            if (pl.isSpectator() || settlementAt(sim, pl).filter(x -> x.id().equals(s.id())).isEmpty()) continue;
            MutableComponent msg = Component.literal("Atenção! Tem " + n + "× " + what + " rondando " + s.name()
                    + ". Alguém pode dar um jeito? Em troca: ").append(Talk.reward(made.get())).append(". ")
                    .append(Talk.button("Aceitar", "/pedidos aceitar " + made.get().number(), "Aceitar o pedido nº" + made.get().number()));
            Talk.say(pl, giver, msg);
        }
    }

    /** Última vez que cada jogador foi avisado de perigo nesta vila. */
    private static final Map<String, Long> warned = new HashMap<>();

    /** 5.1: um morador que gosta do jogador avisa dos monstros por perto. */
    private static void warnFriends(WorldSim sim, ServerLevel level, Settlement s, EntityType<?> type, int n, long now) {
        for (ServerPlayer pl : level.players()) {
            if (pl.isSpectator() || settlementAt(sim, pl).filter(x -> x.id().equals(s.id())).isEmpty()) continue;
            String key = s.id() + "|" + pl.getUUID();
            Long last = warned.get(key);
            if (last != null && now - last < 3 * 60 * 20) continue;
            for (PersonaBody b : level.getEntitiesOfClass(PersonaBody.class, pl.getBoundingBox().inflate(16))) {
                Persona p = b.personaId().flatMap(sim.personas()::get).filter(Persona::alive).orElse(null);
                if (p == null || p.home().filter(s.id()::equals).isEmpty()) continue;
                var o = p.mind().opinionOf(dev.aetherfall.lwe.sim.memory.Subject.player(pl.getUUID()), p.personality(), now);
                if (Talk.Mood.of(o) != Talk.Mood.FRIEND) continue;
                warned.put(key, now);
                b.getLookControl().setLookAt(pl);
                String monster = (n == 1 ? "um " : n + "× ") + type.getDescription().getString();
                Talk.say(pl, p, Talk.scene(sim, p, pl, Optional.of(s)).mood("friend").var("monstro", monster)
                        .line("warn", "Cuidado, {nome}! Tem {monstro} rondando por aqui."));
                break;
            }
        }
    }

    // ------------------------------------------------------------------ abates

    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity().level().isClientSide() || !(e.getSource().getEntity() instanceof ServerPlayer player)) return;
        Optional<WorldSim> simOpt = LweServer.get().flatMap(LweServer::sim);
        if (simOpt.isEmpty()) return;
        WorldSim sim = simOpt.get();
        Entity dead = e.getEntity();
        Key type = DimensionKeys.key(BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType()));
        long now = player.server.overworld().getGameTime();
        var where = DimensionKeys.location(dead.level(), dead.position());
        for (Request r : sim.requests().book().acceptedBy(player.getUUID())) {
            if (r.kind() != Request.Kind.SLAY || r.item().filter(type::equals).isEmpty()) continue;
            Settlement s = sim.communities().settlement(r.settlement()).orElse(null);
            if (s == null || s.center().horizontalDistance(where) > s.radius() + 48) continue;
            if (!sim.requests().killed(r, now)) continue;
            if (sim.requests().ready(r)) {
                player.sendSystemMessage(Component.literal("Pedido nº" + r.number() + " cumprido! Fale com alguém de "
                        + s.name() + " para receber a recompensa.").withStyle(ChatFormatting.GREEN));
            } else {
                player.sendSystemMessage(Component.literal("Pedido nº" + r.number() + ": " + r.progress() + "/" + r.amount())
                        .withStyle(ChatFormatting.GRAY));
            }
            return;
        }
    }

    // ------------------------------------------------------------------ /pedidos

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("pedidos")
                .executes(Requests::list)
                .then(Commands.literal("aceitar").then(Commands.argument("numero", IntegerArgumentType.integer(1))
                        .executes(c -> accept(c, IntegerArgumentType.getInteger(c, "numero")))))
                .then(Commands.literal("desistir").then(Commands.argument("numero", IntegerArgumentType.integer(1))
                        .executes(c -> giveUp(c, IntegerArgumentType.getInteger(c, "numero"))))));
    }

    private static int list(CommandContext<CommandSourceStack> c) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return 0;
        List<Request> mine = sim.requests().book().acceptedBy(player.getUUID());
        if (mine.isEmpty()) player.sendSystemMessage(Component.literal("Você não aceitou nenhum pedido.").withStyle(ChatFormatting.GRAY));
        else player.sendSystemMessage(Component.literal("Seus pedidos:").withStyle(ChatFormatting.GOLD));
        long now = player.server.overworld().getGameTime();
        for (Request r : mine) {
            String place = sim.communities().settlement(r.settlement()).map(Settlement::name).orElse("?");
            long left = Math.max(0, r.expires() - now) / 1000;
            player.sendSystemMessage(Component.literal(" nº" + r.number() + " (" + place + "): ").append(Talk.describe(r).copy())
                    .append(" — " + r.progress() + "/" + r.amount() + ", prazo: " + left + " horas de jogo ")
                    .append(Talk.button("Desistir", "/pedidos desistir " + r.number(), "Desistir deste pedido")));
        }
        settlementAt(sim, player).ifPresent(s -> {
            for (Request r : sim.requests().book().activeIn(s.id())) {
                if (r.state() != Request.State.OPEN) continue;
                player.sendSystemMessage(Component.literal(" Aberto em " + s.name() + ", nº" + r.number() + ": ")
                        .append(Talk.describe(r).copy()).append(" → ").append(Talk.reward(r)).append(" ")
                        .append(Talk.button("Aceitar", "/pedidos aceitar " + r.number(), "Aceitar")));
            }
        });
        return mine.size();
    }

    private static int accept(CommandContext<CommandSourceStack> c, int number) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return 0;
        Request r = sim.requests().book().byNumber(number).orElse(null);
        if (r == null || !r.state().active()) {
            player.sendSystemMessage(Component.literal("Esse pedido não existe mais.").withStyle(ChatFormatting.RED));
            return 0;
        }
        Settlement s = sim.communities().settlement(r.settlement()).orElse(null);
        if (s == null) return 0;
        if (s.center().horizontalDistance(DimensionKeys.location(player.level(), player.position())) > s.radius() + 48) {
            player.sendSystemMessage(Component.literal("Vá até " + s.name() + " para aceitar esse pedido.").withStyle(ChatFormatting.RED));
            return 0;
        }
        long now = player.server.overworld().getGameTime();
        Optional<String> why = sim.requests().accept(r, player.getUUID(), now);
        if (why.isPresent()) {
            player.sendSystemMessage(Component.literal(why.get()).withStyle(ChatFormatting.RED));
            return 0;
        }
        player.sendSystemMessage(Component.literal("Pedido nº" + r.number() + " aceito: ").withStyle(ChatFormatting.GREEN)
                .append(Talk.describe(r).copy()).append(". ")
                .append(r.kind() == Request.Kind.SLAY ? "Depois volte e fale com alguém da vila."
                        : "Traga e fale com alguém de " + s.name() + ".")
                .append(" (/pedidos para ver)"));
        return 1;
    }

    private static int giveUp(CommandContext<CommandSourceStack> c, int number) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        WorldSim sim = LweServer.get().flatMap(LweServer::sim).orElse(null);
        if (sim == null) return 0;
        Request r = sim.requests().book().byNumber(number).orElse(null);
        long now = player.server.overworld().getGameTime();
        if (r == null || !sim.requests().giveUp(r, player.getUUID(), now)) {
            player.sendSystemMessage(Component.literal("Você não tem esse pedido.").withStyle(ChatFormatting.RED));
            return 0;
        }
        player.sendSystemMessage(Component.literal("Você desistiu do pedido nº" + number + ".").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    public static void clear() {
        seenBefore.clear();
        warned.clear();
    }
}
