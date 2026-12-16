package dev.aetherfall.lwe.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * Vigia com luneta e arma de longe (pedido do dono, 2026-12-13: "um vigia pode ter uma besta e uma luneta, ou um arco
 * e uma luneta").
 *
 * <p>Contrato com o posto de vigia (torre da vila, nave): quem põe a luneta na mão principal é o posto; NPC com luneta
 * na mão principal é vigia. Daqui para a frente, o corpo cuida sozinho:
 * <ul>
 *   <li>vigiando: luneta no olho (mão direita) e a arma na mão esquerda. Cada vigia tem sempre a mesma arma, besta ou
 *       arco, escolhida pela Persona;</li>
 *   <li>inimigo à vista a até 20 blocos: troca de mão (arma na direita, luneta na esquerda), mira, puxa e atira. O arco
 *       atira mais rápido; a besta demora mais para carregar e a flecha vai mais longe e mais reta;</li>
 *   <li>3 segundos sem inimigo: volta a luneta para o olho.</li>
 * </ul>
 * Funciona também no posto da nave (onde a rotina da aldeia fica parada): o vigia não sai do lugar para lutar.
 *
 * <p>Flechas: não saem do estoque (ainda) e não podem ser recolhidas por jogadores. A procura de alvo roda uma vez por
 * segundo por vigia, só nas entidades a até 20 blocos.
 */
public final class LookoutArcher {
    static final double RANGE = 20;
    static final int BOW_DRAW = 20, CROSSBOW_LOAD = 30, CALM_TICKS = 60;

    private LookoutArcher() {}

    /** Estado de um vigia (não é salvo: o corpo não é salvo). */
    public static final class State {
        @Nullable LivingEntity target;
        int charge;           // ticks puxando/carregando
        int calm;             // ticks sem alvo
        boolean armed;        // trocou para a arma
        boolean gaveWeapon;   // a arma na mão esquerda fui eu que dei

        /** Ticks puxando/carregando (0 = não está mirando): o escudo de quem é alvo levanta (combate tático). */
        public int charge() { return charge; }

        /** Em quem o vigia está mirando (nulo: ninguém). */
        @Nullable
        public LivingEntity target() { return target; }
    }

    /** Este NPC é vigia: luneta na mão principal, ou trocou para a arma no meio da luta. */
    public static boolean isLookout(CivilianBody b) {
        return b.getMainHandItem().is(Items.SPYGLASS) || b.archer.armed;
    }

    /** Besta ou arco, sempre o mesmo para a mesma Persona. */
    static net.minecraft.world.item.Item weaponOf(CivilianBody b) {
        var id = b.personaId().orElse(b.getUUID());
        return (id.getLeastSignificantBits() & 1) == 0 ? Items.CROSSBOW : Items.BOW;
    }

    static boolean ranged(ItemStack s) {
        return s.is(Items.BOW) || s.is(Items.CROSSBOW);
    }

    /** Uma vez por tick, no servidor. */
    static void tick(CivilianBody b, ServerLevel level) {
        State st = b.archer;
        if (!isLookout(b)) {
            // Saiu do posto: devolve a arma que eu dei.
            if (st.gaveWeapon && ranged(b.getOffhandItem())) b.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            st.gaveWeapon = false;
            st.target = null;
            return;
        }
        if (!st.armed && !ranged(b.getOffhandItem())) {
            b.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(weaponOf(b)));
            b.setDropChance(EquipmentSlot.OFFHAND, 0f);
            st.gaveWeapon = true;
        }
        if (b.tickCount % 20 == 0) st.target = findTarget(b, level, st.target);
        LivingEntity t = st.target;
        if (t != null && (!t.isAlive() || t.distanceToSqr(b) > sq(range(b, t)))) t = st.target = null;
        if (t == null) {
            st.charge = 0;
            if (st.armed && ++st.calm > CALM_TICKS) swap(b, false);
            return;
        }
        st.calm = 0;
        if (!st.armed) swap(b, true);
        b.getLookControl().setLookAt(t, 30f, 30f);
        boolean crossbow = b.getMainHandItem().is(Items.CROSSBOW);
        b.busyHands(crossbow ? CivilianBody.HANDS_CROSSBOW : CivilianBody.HANDS_BOW, 10);
        if (st.charge == 0 && crossbow)
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), b.getSoundSource(), 0.5f, 1f);
        if (++st.charge < (crossbow ? CROSSBOW_LOAD : BOW_DRAW)) return;
        if (!b.hasLineOfSight(t)) return;   // segura a flecha puxada até ver o alvo
        shoot(b, level, t, crossbow);
        st.charge = 0;
    }

    /** Troca de mão: arma na direita para atirar ({@code toWeapon}), ou luneta de volta ao olho. */
    static void swap(CivilianBody b, boolean toWeapon) {
        ItemStack main = b.getMainHandItem(), off = b.getOffhandItem();
        if (toWeapon ? !(main.is(Items.SPYGLASS) && ranged(off)) : !(ranged(main) && off.is(Items.SPYGLASS))) {
            b.archer.armed = toWeapon && ranged(main);
            return;
        }
        b.setItemSlot(EquipmentSlot.MAINHAND, off);
        b.setItemSlot(EquipmentSlot.OFFHAND, main);
        b.setDropChance(EquipmentSlot.MAINHAND, 0f);
        b.setDropChance(EquipmentSlot.OFFHAND, 0f);
        b.archer.armed = toWeapon;
        b.archer.calm = 0;
    }

    @Nullable
    private static LivingEntity findTarget(CivilianBody b, ServerLevel level, @Nullable LivingEntity current) {
        if (current != null && current.isAlive() && current.distanceToSqr(b) < sq(range(b, current)) && b.hasLineOfSight(current)) return current;
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        // Procura até o alcance máximo com a altura (do alto da torre o vigia vê e alcança mais longe).
        double far = RANGE * dev.aetherfall.lwe.core.LweConfig.highGround().maxFactor();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(far, 24, far),
                e -> e != b && b.isThreat(e) && !(e instanceof net.minecraft.world.entity.monster.Creeper && e.distanceToSqr(b) < 9))) {
            double d = e.distanceToSqr(b);
            if (d < bestD && d < sq(range(b, e)) && b.hasLineOfSight(e)) {
                best = e;
                bestD = d;
            }
        }
        return best;
    }

    /** Alcance contra este alvo, com a vantagem de altura. */
    static double range(CivilianBody b, LivingEntity t) {
        return dev.aetherfall.lwe.sim.combat.HighGround.range(RANGE, b.getY() - t.getY(), dev.aetherfall.lwe.core.LweConfig.highGround());
    }

    private static double sq(double v) {
        return v * v;
    }

    private static void shoot(CivilianBody b, ServerLevel level, LivingEntity t, boolean crossbow) {
        ItemStack weapon = b.getMainHandItem();
        AbstractArrow arrow = ProjectileUtil.getMobArrow(b, new ItemStack(Items.ARROW), 1f, weapon);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        double dx = t.getX() - b.getX(), dy = t.getY(0.3333) - arrow.getY(), dz = t.getZ() - b.getZ();
        double flat = Math.max(0.1, Math.sqrt(dx * dx + dz * dz));
        // Mira contando a queda da flecha (a mesma conta do besteiro do grupo): do alto da torre, de longe, acerta.
        float speed = crossbow ? 3.0f : 2.6f;
        double pitch = dev.aetherfall.lwe.combat.SquadArcher.aim(flat, dy, speed, false);
        double hz = Math.cos(pitch);
        arrow.shoot(dx / flat * hz, Math.sin(pitch), dz / flat * hz, speed, crossbow ? 3f : 5f);
        b.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        level.playSound(null, b.getX(), b.getY(), b.getZ(), crossbow ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT,
                b.getSoundSource(), 1f, 1f / (b.getRandom().nextFloat() * 0.4f + 0.8f));
        level.addFreshEntity(arrow);
    }
}
