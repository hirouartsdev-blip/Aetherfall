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
    /**
     * Ritmo de gente, não de metralhadora (pedido do dono): a besta recarrega devagar (2,5 s) e o arco é puxado em ~1 s;
     * depois de cada tiro, um tempo para pegar outra flecha da aljava ou firmar o virote (1 a 2 s, sorteado para cada
     * tiro, para os atiradores não dispararem todos juntos). Uns 2,5 s por flecha e 3,5 s por virote.
     */
    static final int LOAD = 50, BOW_DRAW = 22, RECOVER_BOW = 24, RECOVER_CROSSBOW = 20, RECOVER_JITTER = 20;
    static final double RANGE = 32, KEEP_MIN = 14, KEEP_MAX = 24;

    private SquadArcher() {}

    public static void tick(CivilianBody b, CombatState st, ServerLevel level) {
        if (!CombatRoles.ranged(b)) {
            st.charge = 0;
            return;
        }
        LivingEntity t = b.getTarget();
        double range = range(b, t);
        if (t == null || !t.isAlive() || t.distanceToSqr(b) > range * range || b.retreating()) {
            st.charge = 0;
            return;
        }
        boolean crossbow = b.getMainHandItem().is(Items.CROSSBOW);
        b.getLookControl().setLookAt(t, 30f, 30f);
        if (st.recover > 0) {
            st.recover--;   // pegando outra flecha
            return;
        }
        b.busyHands(crossbow ? CivilianBody.HANDS_CROSSBOW : CivilianBody.HANDS_BOW, 10);
        if (st.charge == 0 && crossbow)
            level.playSound(null, b.getX(), b.getY(), b.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), b.getSoundSource(), 0.5f, 1f);
        if (st.charge < LOAD + 40) st.charge++;
        if (st.charge < (crossbow ? LOAD : BOW_DRAW)) return;
        if (!b.hasLineOfSight(t)) return;   // segura carregada até ver o alvo
        shoot(b, level, t, crossbow, friendInTheWay(b, level, t));
        st.charge = 0;
        st.recover = (crossbow ? RECOVER_CROSSBOW : RECOVER_BOW) + b.getRandom().nextInt(RECOVER_JITTER + 1);
    }

    /** Alcance contra este alvo, com a vantagem de altura (de cima do muro ou do morro alcança mais longe). */
    public static double range(CivilianBody b, @org.jetbrains.annotations.Nullable LivingEntity t) {
        if (t == null) return RANGE;
        return dev.aetherfall.lwe.sim.combat.HighGround.range(RANGE, b.getY() - t.getY(), dev.aetherfall.lwe.core.LweConfig.highGround());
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
        double dx = t.getX() - b.getX(), dy = t.getY(0.5) - arrow.getY(), dz = t.getZ() - b.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        // Arco puxado inteiro (como o jogador) e besta: flecha rápida. A mira conta a queda da flecha.
        float speed = crossbow ? 3.15f : 2.8f;
        double pitch = aim(flat, dy, speed, lob);
        double h = Math.cos(pitch);
        arrow.shoot(dx / flat * h, Math.sin(pitch), dz / flat * h, speed, crossbow ? 2f : 3.5f);
        b.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, b.getX(), b.getY(), b.getZ(), crossbow ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT,
                b.getSoundSource(), 1f, 1f / (b.getRandom().nextFloat() * 0.4f + 0.8f));
        level.addFreshEntity(arrow);
    }

    /**
     * Ângulo de tiro (radianos) para a flecha cair no alvo a {@code flat} blocos e {@code dy} de altura, simulando a
     * queda (0,05 por tick) e o freio do ar (0,99) do Minecraft. {@code lob}: o ângulo alto (por cima dos amigos).
     */
    public static double aim(double flat, double dy, float speed, boolean lob) {
        double best = Math.atan2(dy, flat), bestErr = Double.MAX_VALUE;
        // De -80° (do alto do muro, atirando bem para baixo) até 70° (arco alto).
        for (int i = -80; i <= 70; i++) {
            double a = Math.toRadians(i);
            if (lob && i < 25) continue;
            double vx = Math.cos(a) * speed, vy = Math.sin(a) * speed, x = 0, y = 0;
            for (int t = 0; t < 100 && x < flat; t++) {
                x += vx;
                y += vy;
                vx *= 0.99;
                vy = vy * 0.99 - 0.05;
            }
            if (x < flat) continue;      // não alcança
            double err = Math.abs(y - dy);
            if (err < bestErr) {
                bestErr = err;
                best = a;
                if (!lob && err < 0.5) break; // o ângulo mais baixo que acerta
            }
        }
        return best;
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
