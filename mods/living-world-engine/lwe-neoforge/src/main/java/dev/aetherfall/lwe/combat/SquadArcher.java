package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Besteiro do grupo: fica atrás da parede (ou a meia distância) e atira no alvo. Carrega a besta (1,5 s), espera ter
 * o alvo à vista e atira. Se um companheiro está na frente, atira em arco, por cima dele (a flecha sobe e cai), em vez
 * de acertar as costas do amigo. As flechas não podem ser recolhidas (como as do vigia).
 */
public final class SquadArcher {
    static final int LOAD = 30, BOW_DRAW = 22;
    static final double RANGE = 22, KEEP_MIN = 6, KEEP_MAX = 14;

    private SquadArcher() {}

    public static void tick(CivilianBody b, CombatState st, ServerLevel level) {
        if (!CombatRoles.ranged(b)) {
            st.charge = 0;
            return;
        }
        LivingEntity t = b.getTarget();
        if (t == null || !t.isAlive() || t.distanceToSqr(b) > RANGE * RANGE || b.retreating()) {
            st.charge = 0;
            return;
        }
        boolean crossbow = b.getMainHandItem().is(Items.CROSSBOW);
        b.getLookControl().setLookAt(t, 30f, 30f);
        b.busyHands(crossbow ? CivilianBody.HANDS_CROSSBOW : CivilianBody.HANDS_BOW, 10);
        if (st.charge == 0 && crossbow)
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), b.getSoundSource(), 0.5f, 1f);
        if (st.charge < LOAD + 40) st.charge++;
        if (st.charge < (crossbow ? LOAD : BOW_DRAW)) return;
        if (!b.hasLineOfSight(t)) return;   // segura carregada até ver o alvo
        shoot(b, level, t, crossbow, friendInTheWay(b, level, t));
        st.charge = 0;
    }

    /** Algum aliado na linha de tiro (até 1 bloco de lado). */
    static boolean friendInTheWay(CivilianBody b, ServerLevel level, LivingEntity t) {
        Vec3 from = b.getEyePosition(), to = t.getEyePosition();
        AABB box = new AABB(from, to).inflate(1.0);
        for (CivilianBody c : level.getEntitiesOfClass(CivilianBody.class, box, c -> c != b && c.isAlly(b))) {
            if (c.getBoundingBox().inflate(0.4).clip(from, to).isPresent()) return true;
        }
        return false;
    }

    static void shoot(CivilianBody b, ServerLevel level, LivingEntity t, boolean crossbow, boolean lob) {
        ItemStack weapon = b.getMainHandItem();
        AbstractArrow arrow = ProjectileUtil.getMobArrow(b, new ItemStack(Items.ARROW), 1f, weapon);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        double dx = t.getX() - b.getX(), dy = t.getY(0.3333) - arrow.getY(), dz = t.getZ() - b.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        float speed = crossbow ? 3.0f : 1.6f;
        double arc = crossbow ? 0.06 : 0.2;
        if (lob) {
            // Por cima dos companheiros: mais devagar e mais alto, a flecha cai em cima do alvo.
            speed = crossbow ? 1.7f : 1.4f;
            arc = 0.45;
        }
        arrow.shoot(dx, dy + flat * arc, dz, speed, crossbow ? 3f : 6f);
        b.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, b.getX(), b.getY(), b.getZ(), crossbow ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT,
                b.getSoundSource(), 1f, 1f / (b.getRandom().nextFloat() * 0.4f + 0.8f));
        level.addFreshEntity(arrow);
    }

    /** Onde o besteiro sem formação fica: a meia distância do alvo, do lado dele. */
    public static Vec3 keepDistance(CivilianBody b, LivingEntity t) {
        Vec3 away = b.position().subtract(t.position()).multiply(1, 0, 1);
        double d = away.length();
        if (d >= KEEP_MIN && d <= KEEP_MAX) return null;
        if (d < 1e-3) away = new Vec3(1, 0, 0);
        double want = d < KEEP_MIN ? KEEP_MIN + 2 : KEEP_MAX - 2;
        return t.position().add(away.normalize().scale(want));
    }
}
