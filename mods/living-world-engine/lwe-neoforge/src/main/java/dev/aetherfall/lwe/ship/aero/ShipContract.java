package dev.aetherfall.lwe.ship.aero;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.core.LweServer;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Contrato de escolta: o jogador sobe numa nave em serviço (patrulha, cargueiro, transporte) e vira um soldado a bordo.
 * Não pilota nada: fica na nave até a próxima chegada que conta (o fim da viagem, ou uma volta inteira da patrulha) e
 * recebe esmeraldas, mais uma por inimigo que derrubar no caminho. Se largar a nave por mais de um minuto, perde o
 * contrato.
 */
public final class ShipContract {
    private ShipContract() {}

    /** Esmeraldas por bloco de viagem (mínimo {@link #MIN_PAY}). */
    static final double PAY_PER_BLOCK = 1.0 / 50;
    static final int MIN_PAY = 3;
    /** Fora da nave por mais que isto (ticks), o contrato acaba. */
    static final int AWAY_TICKS = 20 * 60;
    /** Uma oferta por jogador a cada tanto (ticks), para não encher o chat. */
    static final int OFFER_EVERY = 20 * 60 * 3;

    public static final class Contract {
        final UUID player;
        final String name;
        int pay, kills;
        long awaySince = -1;

        Contract(UUID player, String name, int pay) {
            this.player = player;
            this.name = name;
            this.pay = pay;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putUUID("player", player);
            t.putString("name", name);
            t.putInt("pay", pay);
            t.putInt("kills", kills);
            return t;
        }

        static Contract load(CompoundTag t) {
            Contract c = new Contract(t.getUUID("player"), t.getString("name"), t.getInt("pay"));
            c.kills = t.getInt("kills");
            return c;
        }
    }

    private static final Map<UUID, Long> LAST_OFFER = new HashMap<>();

    // ------------------------------------------------------------------ tick

    /** Uma vez por segundo, para cada nave tripulada e carregada que esteja em serviço. */
    static void tick(ServerLevel level, AeroShip ship, long now) {
        if (ship.mission == null && ship.contracts.isEmpty()) return;
        SubLevelAccess body = AeroShips.body(level, ship).orElse(null);
        if (body == null) return;
        var p = body.logicalPose().position();
        Vec3 center = new Vec3(p.x(), p.y(), p.z());
        // Quem tem contrato: está a bordo? Longe por muito tempo, perde.
        for (var it = ship.contracts.iterator(); it.hasNext(); ) {
            Contract c = it.next();
            ServerPlayer pl = level.getServer().getPlayerList().getPlayer(c.player);
            boolean aboard = pl != null && pl.level() == level && aboard(body, ship, pl);
            if (aboard) {
                c.awaySince = -1;
                continue;
            }
            if (c.awaySince < 0) {
                c.awaySince = now;
                if (pl != null) say(pl, ship, "Volta para a nave! Se ficar fora, perde o contrato.", ChatFormatting.YELLOW);
            } else if (now - c.awaySince > AWAY_TICKS) {
                it.remove();
                AeroShips.dirty();
                if (pl != null) say(pl, ship, "Você largou o posto. Contrato desfeito, sem pagamento.", ChatFormatting.RED);
                LivingWorld.LOG.info("Living World: nave {}: {} perdeu o contrato (fora da nave)", ship.id, c.name);
            }
        }
        // Quem subiu sem contrato: o capitão oferece.
        if (ship.mission == null || ship.mission.stops.size() < 2) return;
        for (ServerPlayer pl : level.players()) {
            if (pl.distanceToSqr(center) > 48 * 48 || find(ship, pl.getUUID()) != null || inAnyContract(pl.getUUID())) continue;
            if (!aboard(body, ship, pl)) continue;
            Long last = LAST_OFFER.get(pl.getUUID());
            if (last != null && now - last < OFFER_EVERY) continue;
            CivilianBody cap = captain(ship);
            if (cap == null || cap.isThreat(pl)) continue;
            LAST_OFFER.put(pl.getUUID(), now);
            offer(pl, ship);
        }
    }

    /** O jogador está dentro da caixa da nave (contando a pose dela no mundo). */
    static boolean aboard(SubLevelAccess body, AeroShip ship, ServerPlayer pl) {
        if (ship.min == null || ship.max == null) return false;
        Vec3 q = body.logicalPose().transformPositionInverse(pl.position());
        return q.x >= ship.min.getX() - 1 && q.x <= ship.max.getX() + 2
                && q.z >= ship.min.getZ() - 1 && q.z <= ship.max.getZ() + 2
                && q.y >= ship.min.getY() - 1 && q.y <= ship.max.getY() + 2;
    }

    private static void offer(ServerPlayer pl, AeroShip ship) {
        ShipMission m = ship.mission;
        int pay = pay(m);
        Vec3 to = m.nextStop();
        String job = switch (m.kind) {
            case PATROL -> String.format(Locale.ROOT, "Estamos de patrulha (uma volta de uns %.0f blocos)", m.tripLength());
            case CARGO -> String.format(Locale.ROOT, "Levamos carga até %.0f %.0f", to.x, to.z);
            case TRANSPORT -> String.format(Locale.ROOT, "Levamos passageiros até %.0f %.0f", to.x, to.z);
            case TRADE -> String.format(Locale.ROOT, "Levo mercadoria até a próxima vila, em %.0f %.0f", to.x, to.z);
            case RAID -> String.format(Locale.ROOT, "Vamos atacar a vila em %.0f %.0f", to.x, to.z);
        };
        MutableComponent accept = Component.literal("[Aceitar contrato]").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/contrato aceitar"))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Você fica a bordo defendendo a nave até a chegada"))));
        say(pl, ship, job + ". Quer vir de escolta? Pago " + pay + " esmeraldas na chegada e mais 1 por inimigo abatido. ", ChatFormatting.WHITE, accept);
    }

    static int pay(ShipMission m) {
        return Math.max(MIN_PAY, (int) Math.ceil(m.tripLength() * PAY_PER_BLOCK));
    }

    // ------------------------------------------------------------------ eventos da missão

    /** A nave chegou a um ponto que conta: paga quem está a bordo com contrato. */
    static void arrived(ServerLevel level, AeroShip ship, int stop) {
        if (ship.contracts.isEmpty()) return;
        SubLevelAccess body = AeroShips.body(level, ship).orElse(null);
        for (var it = ship.contracts.iterator(); it.hasNext(); ) {
            Contract c = it.next();
            ServerPlayer pl = level.getServer().getPlayerList().getPlayer(c.player);
            if (pl == null || body == null || !aboard(body, ship, pl)) continue; // fora da nave na chegada: espera voltar
            int total = c.pay + c.kills;
            ItemStack em = new ItemStack(Items.EMERALD, total);
            if (!pl.getInventory().add(em)) pl.drop(em, false);
            say(pl, ship, "Chegamos. Aqui estão suas " + total + " esmeraldas (" + c.pay + " da viagem"
                    + (c.kills > 0 ? " + " + c.kills + " por abates" : "") + "). Bom trabalho, soldado!", ChatFormatting.GREEN);
            LivingWorld.LOG.info("Living World: nave {} pagou {} esmeraldas a {} ({} abates)", ship.id, total, c.name, c.kills);
            it.remove();
        }
        AeroShips.dirty();
    }

    static void newLeg(AeroShip ship) {}

    /** Abate de quem tem contrato: monstro, ou alguém que o capitão da nave considera inimigo. */
    public static void onDeath(LivingDeathEvent e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer pl)) return;
        LivingEntity victim = e.getEntity();
        for (AeroShip ship : AeroShips.all()) {
            Contract c = find(ship, pl.getUUID());
            if (c == null) continue;
            CivilianBody cap = captain(ship);
            boolean enemy = victim instanceof net.minecraft.world.entity.monster.Enemy
                    || (cap != null && victim instanceof CivilianBody cb && cap.hostileTo(cb));
            if (!enemy) return;
            if (victim instanceof CivilianBody cb && cb.personaId().map(ship.crew::contains).orElse(false)) return;
            c.kills++;
            AeroShips.dirty();
            pl.displayClientMessage(Component.literal("Abate pela nave: +1 esmeralda (" + c.kills + " no contrato)").withStyle(ChatFormatting.GOLD), true);
            return;
        }
    }

    // ------------------------------------------------------------------ comandos do jogador

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("contrato")
                .then(Commands.literal("aceitar").executes(ShipContract::accept))
                .then(Commands.literal("status").executes(ShipContract::status))
                .then(Commands.literal("sair").executes(ShipContract::quit)));
    }

    private static int accept(CommandContext<CommandSourceStack> c) {
        ServerPlayer pl = c.getSource().getPlayer();
        if (pl == null) return 0;
        ServerLevel level = c.getSource().getLevel();
        if (inAnyContract(pl.getUUID())) {
            c.getSource().sendFailure(Component.literal("Você já tem um contrato (veja /contrato status)"));
            return 0;
        }
        for (AeroShip ship : AeroShips.all()) {
            if (ship.mission == null || ship.mission.stops.size() < 2 || ship.state != AeroShip.State.CREWED) continue;
            SubLevelAccess body = AeroShips.body(level, ship).orElse(null);
            if (body == null || !aboard(body, ship, pl)) continue;
            CivilianBody cap = captain(ship);
            if (cap == null || cap.isThreat(pl)) continue;
            Contract k = new Contract(pl.getUUID(), pl.getGameProfile().getName(), pay(ship.mission));
            ship.contracts.add(k);
            AeroShips.dirty();
            say(pl, ship, "Fechado! Fique a bordo e ajude a defender a nave. Pagamento na chegada: " + k.pay + " esmeraldas + 1 por abate.", ChatFormatting.GREEN);
            LivingWorld.LOG.info("Living World: nave {}: {} aceitou contrato de escolta ({} esmeraldas)", ship.id, k.name, k.pay);
            return 1;
        }
        c.getSource().sendFailure(Component.literal("Suba numa nave em serviço (patrulha, carga ou transporte) para fechar um contrato"));
        return 0;
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        ServerPlayer pl = c.getSource().getPlayer();
        if (pl == null) return 0;
        for (AeroShip ship : AeroShips.all()) {
            Contract k = find(ship, pl.getUUID());
            if (k == null) continue;
            c.getSource().sendSuccess(() -> Component.literal("Contrato na nave " + ship.id + ": " + k.pay + " esmeraldas na chegada + "
                    + k.kills + " por abates · " + (ship.mission != null ? ship.mission.describe() : "sem missão")), false);
            return 1;
        }
        c.getSource().sendSuccess(() -> Component.literal("Sem contrato"), false);
        return 0;
    }

    private static int quit(CommandContext<CommandSourceStack> c) {
        ServerPlayer pl = c.getSource().getPlayer();
        if (pl == null) return 0;
        for (AeroShip ship : AeroShips.all())
            if (ship.contracts.removeIf(k -> k.player.equals(pl.getUUID()))) {
                AeroShips.dirty();
                c.getSource().sendSuccess(() -> Component.literal("Contrato desfeito, sem pagamento"), false);
                return 1;
            }
        c.getSource().sendFailure(Component.literal("Sem contrato"));
        return 0;
    }

    // ------------------------------------------------------------------ ajudantes

    @Nullable
    static Contract find(AeroShip ship, UUID player) {
        for (Contract c : ship.contracts) if (c.player.equals(player)) return c;
        return null;
    }

    static boolean inAnyContract(UUID player) {
        for (AeroShip s : AeroShips.all()) if (find(s, player) != null) return true;
        return false;
    }

    @Nullable
    static CivilianBody captain(AeroShip ship) {
        var emb = LweServer.get().flatMap(LweServer::embodiment).orElse(null);
        if (emb == null) return null;
        for (UUID id : ship.crew) {
            var b = emb.body(id).orElse(null);
            if (b instanceof CivilianBody cb && cb.isAlive()) return cb;
        }
        return null;
    }

    private static void say(ServerPlayer pl, AeroShip ship, String text, ChatFormatting color, Component... extra) {
        CivilianBody cap = captain(ship);
        String who = cap != null ? "Capitão " + cap.getName().getString() : "Nave " + ship.id;
        MutableComponent m = Component.literal("<" + who + "> ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(text).withStyle(color));
        for (Component x : extra) m.append(x);
        pl.sendSystemMessage(m);
    }
}
