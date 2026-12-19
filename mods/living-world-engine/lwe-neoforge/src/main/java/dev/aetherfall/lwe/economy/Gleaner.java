package dev.aetherfall.lwe.economy;

import dev.aetherfall.lwe.LivingWorld;
import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.entity.ai.RoutineStep;
import dev.aetherfall.lwe.sim.economy.StockReason;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persona.Persona;
import dev.aetherfall.lwe.sim.settlement.Settlement;
import dev.aetherfall.lwe.sim.time.Budget;
import dev.aetherfall.lwe.sim.time.BudgetScheduler;
import dev.aetherfall.lwe.sim.world.WorldSim;
import dev.aetherfall.lwe.world.DimensionKeys;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Item que um jogador largou dentro da vila: o aldeão mais perto que está à toa vai até lá, pega e guarda no estoque da
 * vila, como doação (pedido do dono, 2026-12-17: "Eles têm que pegar os itens no chão caso o player dropar também").
 *
 * <ul>
 *   <li>Só item largado por jogador (o item sabe quem o jogou), parado no chão há {@link #SETTLE_TICKS}.</li>
 *   <li>Só item simples: com encantamento, nome, dano ou outro dado próprio fica no chão (o estoque da vila guarda só
 *   o tipo e a quantidade, e esse dado se perderia).</li>
 *   <li>Quem vai: aldeão da própria vila, acordado, fora de luta, a até {@link #REACH} blocos; um aldeão por item.</li>
 *   <li>Estoque cheio: pega o que couber, o resto fica no chão.</li>
 * </ul>
 * Só olha vilas com o centro carregado; nunca carrega chunk.
 */
public final class Gleaner {
    /** Tempo no chão antes de alguém ir buscar (o jogador pode mudar de ideia e pegar de volta). */
    static final int SETTLE_TICKS = 40;
    /** Distância máxima do aldeão até o item. */
    static final double REACH = 32;
    /** Distância em que ele pega. */
    static final double GRAB = 1.8;

    private final MinecraftServer server;
    private final WorldSim sim;

    public Gleaner(MinecraftServer server, WorldSim sim, BudgetScheduler scheduler) {
        this.server = server;
        this.sim = sim;
        scheduler.register("livingworld:gleaner", 20, 9, this::pass);
    }

    private boolean pass(long now, Budget budget) {
        for (Settlement s : sim.communities().settlements()) {
            if (!budget.hasTime()) return false;
            if (s.abandoned()) continue;
            ServerLevel level = server.getLevel(DimensionKeys.levelKey(s.center().dimension()));
            if (level == null) continue;
            BlockPos c = DimensionKeys.blockPos(s.center());
            if (!level.hasChunk(c.getX() >> 4, c.getZ() >> 4)) continue;
            AABB area = new AABB(c).inflate(s.radius(), 32, s.radius());
            List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, area, i -> i.isAlive() && wanted(i));
            if (items.isEmpty()) continue;
            List<CivilianBody> bodies = level.getEntitiesOfClass(CivilianBody.class, area.inflate(REACH),
                    b -> b.isAlive() && !b.isChild() && !b.isSleeping() && b.getTarget() == null && livesIn(b, s));
            Set<UUID> taken = new HashSet<>();
            for (CivilianBody b : bodies) if (b.pickupTarget() != null) taken.add(b.pickupTarget());
            for (ItemEntity item : items) {
                if (taken.contains(item.getUUID())) continue;
                CivilianBody best = null;
                double bestD = REACH * REACH;
                for (CivilianBody b : bodies) {
                    if (b.pickupTarget() != null) continue;
                    // Arma, escudo ou armadura: quem vai buscar é um guarda (pega e já equipa).
                    if (gear(item.getItem()) && !b.isFighter()) continue;
                    double d = b.distanceToSqr(item);
                    if (d < bestD) { bestD = d; best = b; }
                }
                if (best == null) break;
                best.assignPickup(item.getUUID());
                taken.add(item.getUUID());
            }
        }
        return true;
    }

    /** Largado por jogador, parado no chão há um tempo, sem dado próprio. */
    static boolean wanted(ItemEntity i) {
        if (!(i.getOwner() instanceof Player)) return false;
        ItemStack st = i.getItem();
        if (st.isEmpty()) return false;
        // Equipamento dado pelo jogador: o guarda vai buscar logo (1 s), mesmo encantado ou com nome.
        if (gear(st)) return i.getAge() >= 20 && i.onGround();
        if (i.getAge() < SETTLE_TICKS || !i.onGround()) return false;
        return st.getComponentsPatch().isEmpty();
    }

    /** Arma, escudo ou peça de armadura (vai no corpo, não no estoque). */
    static boolean gear(ItemStack st) {
        return dev.aetherfall.lwe.combat.loot.LootJudge.slot(st) != null && !dev.aetherfall.lwe.combat.loot.LootJudge.cursed(st);
    }

    private boolean livesIn(CivilianBody b, Settlement s) {
        return b.persona().flatMap(sim::homeOf).map(h -> h.id().equals(s.id())).orElse(false);
    }

    /**
     * Passo da rotina do aldeão que foi buscar um item: anda até ele e, perto, pega e guarda no estoque. Devolve
     * {@code true} enquanto isso ocupa o aldeão (a rotina não faz outra coisa neste passo).
     */
    public static boolean fetch(CivilianBody body, ServerLevel level, WorldSim sim, Settlement home, long now) {
        UUID id = body.pickupTarget();
        if (!(level.getEntity(id) instanceof ItemEntity item) || !item.isAlive() || !wanted(item)
                || item.distanceToSqr(home.center().x(), home.center().y(), home.center().z()) > (home.radius() + 8.0) * (home.radius() + 8.0)) {
            body.assignPickup(null); // alguém pegou, sumiu ou saiu da vila
            return false;
        }
        if (body.distanceToSqr(item) > GRAB * GRAB) {
            RoutineStep.walk(body, level, item.position(), 0.8f);
            return true;
        }
        body.getNavigation().stop();
        body.getLookControl().setLookAt(item);
        body.swing(InteractionHand.MAIN_HAND);
        ItemStack st = item.getItem();
        // Guarda pegando equipamento: veste na hora se for melhor (alinhamento A7); o que não serve vai ao estoque.
        if (gear(st) && body.isFighter()) {
            ItemStack one = st.copyWithCount(1);
            var left = dev.aetherfall.lwe.combat.loot.Adventurer.offer(body, one);
            if (left.isEmpty()) {
                level.playSound(null, body.blockPosition(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GENERIC.value(),
                        net.minecraft.sounds.SoundSource.NEUTRAL, 1f, 1f);
                if (st.getCount() <= 1) item.discard(); else item.setItem(st.copyWithCount(st.getCount() - 1));
                body.assignPickup(null);
                return true;
            }
            if (!st.getComponentsPatch().isEmpty()) { body.assignPickup(null); return true; } // encantado e pior: fica no chão
        }
        ResourceLocation rl = BuiltInRegistries.ITEM.getKey(st.getItem());
        int in = sim.stockIn(home, Key.of(rl.getNamespace(), rl.getPath()), st.getCount(), StockReason.DONATED, now);
        if (in >= st.getCount()) item.discard();
        else if (in > 0) item.setItem(st.copyWithCount(st.getCount() - in));
        body.assignPickup(null);
        if (in > 0) {
            LivingWorld.LOG.info("Living World: {} pegou {}x {} do chão para o estoque de {}",
                    body.persona().map(Persona::name).orElse("?"), in, rl, home.name());
            dev.aetherfall.lwe.core.LweServer.get().ifPresent(dev.aetherfall.lwe.core.LweServer::markDirty);
        }
        return true;
    }
}
