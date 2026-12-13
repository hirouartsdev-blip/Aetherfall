package dev.aetherfall.lwe.ship.aero;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * A nave do mercador (o Starter, de duas pessoas: o mercador e um ajudante). Roda entre as vilas da rota, para baixo em
 * cada uma e vende ou compra por esmeraldas, para quem estiver perto ({@code /mercador}). Cada venda gasta uma caixa
 * de mercadoria; o estoque volta cheio na base (o primeiro ponto da rota).
 */
public final class ShipTrade {
    private ShipTrade() {}

    /** Caixas de mercadoria com que o mercador sai da base. */
    static final int STOCK = 12;
    /** Até onde o mercador atende (blocos do centro da nave). */
    static final double REACH = 24;

    /** Uma oferta: {@code sell} = o mercador vende o item (o jogador paga); senão, o mercador compra (o jogador entrega). */
    record Offer(Item item, int count, int emeralds, boolean sell, String label) {}

    static final List<Offer> OFFERS = List.of(
            new Offer(Items.COAL, 16, 1, true, "16 carvões"),
            new Offer(Items.BREAD, 8, 1, true, "8 pães"),
            new Offer(Items.ARROW, 16, 1, true, "16 flechas"),
            new Offer(Items.IRON_INGOT, 4, 2, true, "4 lingotes de ferro"),
            new Offer(Items.CROSSBOW, 1, 3, true, "1 besta"),
            new Offer(Items.WHEAT, 12, 1, false, "12 trigos"),
            new Offer(Items.LEATHER, 4, 1, false, "4 couros"));

    // ------------------------------------------------------------------ rota

    /** Chegou numa vila: avisa quem está por perto. */
    static void arrived(ServerLevel level, AeroShip ship) {
        Vec3 c = center(level, ship);
        if (c == null) return;
        LivingWorld.LOG.info("Living World: mercador da nave {} chegou ({} caixas)", ship.id, ship.mission.cargo);
        for (ServerPlayer pl : level.players()) {
            if (pl.distanceToSqr(c) > 96 * 96) continue;
            MutableComponent see = Component.literal("[Ver mercadorias]").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/mercador"))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Chegue perto da nave para comprar"))));
            say(pl, ship, "O mercador chegou! Fico por aqui um minuto e meio. ", ChatFormatting.WHITE, see);
        }
    }

    static void leaving(ServerLevel level, AeroShip ship) {
        Vec3 c = center(level, ship);
        if (c == null) return;
        for (ServerPlayer pl : level.players())
            if (pl.distanceToSqr(c) <= REACH * REACH * 4) say(pl, ship, "Hora de partir. Até a próxima!", ChatFormatting.GRAY);
    }

    // ------------------------------------------------------------------ comandos do jogador

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("mercador")
                .executes(ShipTrade::list)
                .then(Commands.literal("trocar").then(Commands.argument("oferta", IntegerArgumentType.integer(1, OFFERS.size()))
                        .executes(c -> trade(c, IntegerArgumentType.getInteger(c, "oferta") - 1)))));
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        ServerPlayer pl = c.getSource().getPlayer();
        if (pl == null) return 0;
        AeroShip ship = near(c.getSource().getLevel(), pl);
        if (ship == null) {
            c.getSource().sendFailure(Component.literal("Nenhum mercador por perto (chegue a " + (int) REACH + " blocos da nave dele)"));
            return 0;
        }
        say(pl, ship, "Tenho " + ship.mission.cargo + " caixas de mercadoria. Clique para trocar:", ChatFormatting.WHITE);
        for (int i = 0; i < OFFERS.size(); i++) {
            Offer o = OFFERS.get(i);
            String text = o.sell() ? "Vendo " + o.label() + " por " + o.emeralds() + " esmeralda" + (o.emeralds() > 1 ? "s" : "")
                    : "Compro " + o.label() + " por " + o.emeralds() + " esmeralda" + (o.emeralds() > 1 ? "s" : "");
            int n = i + 1;
            pl.sendSystemMessage(Component.literal("  " + text + " ").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(o.sell() ? "[Comprar]" : "[Vender]").withStyle(s -> s.withColor(ChatFormatting.GREEN)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/mercador trocar " + n)))));
        }
        return 1;
    }

    private static int trade(CommandContext<CommandSourceStack> c, int i) {
        ServerPlayer pl = c.getSource().getPlayer();
        if (pl == null) return 0;
        AeroShip ship = near(c.getSource().getLevel(), pl);
        if (ship == null) {
            c.getSource().sendFailure(Component.literal("Nenhum mercador por perto"));
            return 0;
        }
        Offer o = OFFERS.get(i);
        if (o.sell()) {
            if (ship.mission.cargo <= 0) {
                say(pl, ship, "Acabou a mercadoria. Volto cheio da próxima vez.", ChatFormatting.YELLOW);
                return 0;
            }
            if (!take(pl, Items.EMERALD, o.emeralds())) {
                say(pl, ship, "Isso custa " + o.emeralds() + " esmeralda" + (o.emeralds() > 1 ? "s" : "") + ".", ChatFormatting.YELLOW);
                return 0;
            }
            give(pl, new ItemStack(o.item(), o.count()));
            ship.mission.cargo--;
        } else {
            if (!take(pl, o.item(), o.count())) {
                say(pl, ship, "Traga " + o.label() + " que eu pago.", ChatFormatting.YELLOW);
                return 0;
            }
            give(pl, new ItemStack(Items.EMERALD, o.emeralds()));
        }
        AeroShips.dirty();
        say(pl, ship, "Negócio fechado!", ChatFormatting.GREEN);
        LivingWorld.LOG.info("Living World: mercador da nave {} {} {} com {}", ship.id, o.sell() ? "vendeu" : "comprou", o.label(),
                pl.getGameProfile().getName());
        return 1;
    }

    // ------------------------------------------------------------------ ajudantes

    /** Mercador em serviço mais perto do jogador, dentro do alcance (parado numa vila ou de passagem). */
    @Nullable
    static AeroShip near(ServerLevel level, ServerPlayer pl) {
        AeroShip best = null;
        double bestD = REACH * REACH;
        for (AeroShip s : AeroShips.all()) {
            if (s.mission == null || s.mission.kind != ShipMission.Kind.TRADE || s.state != AeroShip.State.CREWED) continue;
            Vec3 c = center(level, s);
            if (c == null) continue;
            double d = pl.distanceToSqr(c);
            if (d <= bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    @Nullable
    private static Vec3 center(ServerLevel level, AeroShip ship) {
        return AeroShips.body(level, ship).map(b -> {
            var p = b.logicalPose().position();
            return new Vec3(p.x(), p.y(), p.z());
        }).orElse(null);
    }

    private static boolean take(ServerPlayer pl, Item item, int n) {
        var inv = pl.getInventory();
        int have = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(item)) have += inv.getItem(i).getCount();
        if (have < n) return false;
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(item)) continue;
            int k = Math.min(n, st.getCount());
            st.shrink(k);
            n -= k;
        }
        return true;
    }

    private static void give(ServerPlayer pl, ItemStack st) {
        if (!pl.getInventory().add(st)) pl.drop(st, false);
    }

    private static void say(ServerPlayer pl, AeroShip ship, String text, ChatFormatting color, Component... extra) {
        CivilianBody cap = ShipContract.captain(ship);
        String who = cap != null ? "Mercador " + cap.getName().getString() : "Mercador";
        MutableComponent m = Component.literal("<" + who + "> ").withStyle(ChatFormatting.GRAY).append(Component.literal(text).withStyle(color));
        for (Component x : extra) m.append(x);
        pl.sendSystemMessage(m);
    }
}
