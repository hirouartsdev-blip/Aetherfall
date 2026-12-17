package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Golem do Aether Golems (mod do dono) na batalha (pedidos do dono, 2026-12-15):
 * <ul>
 *   <li>"quando eles têm um golem, eles têm que deixar o golem ir na frente e ficar atrás caso o golem morrer": o grupo
 *       com golem aliado fica de reserva atrás dele (ver {@code SquadManager});</li>
 *   <li>"eles entram embaixo do golem aliado": ninguém pisa no espaço do golem aliado ({@link #awayFromFriendly});</li>
 *   <li>"o mago com o Zoltraak poderia ir mirando nos braços, pernas e núcleo do golem": {@link #aimAtPart}.</li>
 * </ul>
 * O golem é do lado de quem o despertou (dono pelo Iron's Spells). Leitura do corpo do golem por reflexão: o jar do
 * dono não está em repositório nenhum e nada dele é copiado.
 */
public final class GolemSupport {
    /** Raio do espaço do golem no chão (o golem médio tem ~12 blocos de altura). */
    public static final double FOOTPRINT = 7;
    /** Distância da reserva atrás do golem. */
    public static final double BEHIND = 14;

    private GolemSupport() {}

    public static boolean isGolem(Entity e) {
        return e != null && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("aethergolems")
                && e.getClass().getSimpleName().equals("GolemCoreEntity");
    }

    /** Quem despertou o golem (o mago), pelo Iron's Spells. */
    @Nullable
    public static Entity owner(Entity golem) {
        if (!net.neoforged.fml.ModList.get().isLoaded("irons_spellbooks")) return null;
        try {
            return IronsOwner.of(golem);
        } catch (Throwable t) {
            return null;
        }
    }

    /** O golem é inimigo deste NPC: o dono é de facção hostil. */
    public static boolean hostile(CivilianBody b, Entity golem) {
        return golem.isAlive() && owner(golem) instanceof CivilianBody o && o != b && b.hostileTo(o);
    }

    public static boolean friendly(CivilianBody b, Entity golem) {
        return golem.isAlive() && owner(golem) instanceof CivilianBody o && (o == b || o.isAlly(b));
    }

    /** Golem aliado de pé a até {@code range} blocos. */
    @Nullable
    public static LivingEntity friendlyGolem(CivilianBody b, double range) {
        if (!(b.level() instanceof ServerLevel level)) return null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(range, 24, range), GolemSupport::isGolem))
            if (friendly(b, e)) return e;
        return null;
    }

    /**
     * Dentro do espaço de um golem (o aliado, sempre; o inimigo, se não é com ele que este NPC está brigando): ponto
     * para sair dele. Ninguém fica embaixo do golem levando pisão. Senão nulo.
     */
    @Nullable
    public static Vec3 awayFromFriendly(CivilianBody b) {
        if (!(b.level() instanceof ServerLevel level)) return null;
        LivingEntity g = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, b.getBoundingBox().inflate(FOOTPRINT + 4, 24, FOOTPRINT + 4),
                GolemSupport::isGolem)) {
            if (friendly(b, e) || e != b.getTarget()) {
                g = e;
                break;
            }
        }
        if (g == null) return null;
        Vec3 off = b.position().subtract(g.position()).multiply(1, 0, 1);
        if (off.length() >= FOOTPRINT) return null;
        if (off.lengthSqr() < 1e-3) off = new Vec3(1, 0, 0);
        return g.position().add(off.normalize().scale(FOOTPRINT + 3));
    }

    /** Ponto da reserva: atrás do golem, na direção oposta ao inimigo. */
    public static Vec3 behind(LivingEntity golem, Vec3 enemy, double dist) {
        Vec3 dir = enemy.subtract(golem.position()).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-3) dir = new Vec3(1, 0, 0);
        return golem.position().subtract(dir.normalize().scale(dist));
    }

    /** Lutador de corpo a corpo não vai de espada contra golem: deixa para magos e atiradores. */
    public static boolean meleeSkips(CivilianBody b, LivingEntity e) {
        return isGolem(e) && !CombatRoles.ranged(b) && !dev.aetherfall.lwe.magic.MageCombat.isMage(b);
    }

    // ------------------------------------------------------------------ mira do mago (natural)

    /** Peso de cada parte no sorteio do tiro: pernas mais (derrubam o golem), braços, núcleo às vezes, cabeça raro. */
    static final java.util.Map<String, Double> WEIGHTS = java.util.Map.of(
            "THIGH_LEFT", 2.0, "THIGH_RIGHT", 2.0, "UPPER_ARM_LEFT", 1.5, "UPPER_ARM_RIGHT", 1.5, "CORE", 1.0, "HEAD", 0.4);
    /** Ticks de carga do Zoltraak até 100% (6 pulsos de meio segundo). */
    static final int ZOLTRAAK_FULL = 60;

    /**
     * Tiro novo: o mago escolhe onde mirar (se o alvo é golem), quanto errar e, com o Zoltraak, quanto carregar. Tudo
     * sorteado, como um mago de verdade decidindo na hora, não um robô mirando sempre no mesmo ponto.
     */
    public static String newShot(CivilianBody mage, LivingEntity target, boolean zoltraak) {
        CombatState st = mage.combat;
        var rnd = mage.getRandom();
        st.aimPart = null;
        st.castTicks = 0;
        int grade = mage.persona().flatMap(p -> mage.sim().map(w -> w.magic().circle(p).ordinal())).orElse(1);
        double dist = Math.sqrt(mage.distanceToSqr(target));
        // Erro: cresce com a distância, cai com o grau (Aprendiz ~0,9 bloco a 20 blocos; Arquimago ~0,3).
        double err = Math.max(0.15, 0.9 - 0.15 * grade) * Math.max(0.5, dist / 20);
        st.aimError = new Vec3(rnd.nextGaussian(), rnd.nextGaussian() * 0.7, rnd.nextGaussian()).scale(err * 0.6);
        boolean danger = !mage.level().getEntitiesOfClass(LivingEntity.class, mage.getBoundingBox().inflate(12, 4, 12),
                e -> e != mage && e.isAlive() && ShieldReflex.hostile(mage, e) && !isGolem(e)).isEmpty();
        if (isGolem(target) && mage.level() instanceof ServerLevel level) {
            List<Object[]> pts = points(level, target);
            double total = 0;
            for (Object[] p : pts) total += WEIGHTS.getOrDefault((String) p[0], 0.0);
            double roll = rnd.nextDouble() * total;
            for (Object[] p : pts) {
                roll -= WEIGHTS.getOrDefault((String) p[0], 0.0);
                if (roll <= 0 && WEIGHTS.containsKey((String) p[0])) {
                    st.aimPart = (String) p[0];
                    break;
                }
            }
        }
        // Força do Zoltraak: núcleo com carga cheia; membro com 50 a 85% (corta a junta); soldado ou perigo perto:
        // tiro rápido (17 a 50%).
        double charge;
        if (danger) charge = 0.17 + rnd.nextDouble() * 0.17;
        else if ("CORE".equals(st.aimPart)) charge = 1.0;
        else if (st.aimPart != null) charge = 0.5 + rnd.nextDouble() * 0.35;
        else charge = 0.33 + rnd.nextDouble() * 0.17;
        st.chargeWanted = zoltraak ? (int) Math.ceil(charge * ZOLTRAAK_FULL / 10.0) * 10 : -1;
        return st.aimPart == null ? "corpo" : st.aimPart;
    }

    /** Ponto da mira deste tiro (a parte escolhida, onde ela está agora, mais o erro do mago); nulo se não é golem. */
    @Nullable
    public static Vec3 partPoint(CivilianBody mage, LivingEntity target) {
        if (!isGolem(target) || !(mage.level() instanceof ServerLevel level)) return null;
        String want = mage.combat.aimPart;
        Vec3 at = null;
        for (Object[] p : points(level, target)) if (p[0].equals(want == null ? "CORE" : want)) at = (Vec3) p[1];
        if (at == null) for (Object[] p : points(level, target)) if (p[0].equals("CORE")) at = (Vec3) p[1]; // a parte caiu
        return at == null ? null : at.add(mage.combat.aimError);
    }

    /** Vira o mago para o ponto da mira (o raio sai para onde ele olha). */
    public static void aimAtPart(CivilianBody mage, LivingEntity target) {
        Vec3 p = partPoint(mage, target);
        if (p != null) face(mage, p);
    }

    /** Carregando o Zoltraak: chegou na força escolhida, solta. */
    public static boolean release(CivilianBody mage) {
        CombatState st = mage.combat;
        if (st.chargeWanted < 0) return false;
        return ++st.castTicks >= st.chargeWanted;
    }

    static void face(LivingEntity e, Vec3 at) {
        Vec3 d = at.subtract(e.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        e.setYRot(yaw);
        e.setYHeadRot(yaw);
        e.setYBodyRot(yaw);
        e.setXRot(pitch);
        e.yRotO = yaw;
        e.xRotO = pitch;
    }

    /** Juntas e núcleo do golem agora: {nome, posição}. */
    static List<Object[]> points(ServerLevel level, LivingEntity golem) {
        List<Object[]> out = new ArrayList<>();
        try {
            Object body = golem.getClass().getMethod("getBody").invoke(golem);
            if (body == null) return out;
            Method joints = body.getClass().getMethod("joints", ServerLevel.class);
            for (Object j : (List<?>) joints.invoke(body, level)) {
                Object part = j.getClass().getMethod("part").invoke(j);
                out.add(new Object[] {((Enum<?>) part).name(), vec(j.getClass().getMethod("at").invoke(j))});
            }
            out.add(new Object[] {"CORE", vec(body.getClass().getMethod("coreWorld", ServerLevel.class).invoke(body, level))});
        } catch (ReflectiveOperationException | RuntimeException e) {
            out.clear();
        }
        return out;
    }

    static Vec3 vec(Object v) throws ReflectiveOperationException {
        Class<?> c = v.getClass();
        return new Vec3(c.getField("x").getDouble(v), c.getField("y").getDouble(v), c.getField("z").getDouble(v));
    }
}
