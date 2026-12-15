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

    // ------------------------------------------------------------------ mira nas juntas

    /** Ordem dos tiros no golem: pernas, braços, núcleo (e de novo). */
    static final String[] ORDER = {"THIGH_LEFT", "THIGH_RIGHT", "UPPER_ARM_LEFT", "UPPER_ARM_RIGHT", "CORE"};

    /**
     * Vira o mago (olhar e corpo) para a parte do golem da vez: o raio sai na direção do olhar. {@code shot} é o número
     * do tiro; pula as partes que já caíram. Devolve o nome da parte, ou nulo se não deu para ler o corpo.
     */
    @Nullable
    public static String aimAtPart(CivilianBody mage, LivingEntity golem, int shot) {
        if (!(mage.level() instanceof ServerLevel level)) return null;
        List<Object[]> points = points(level, golem);
        if (points.isEmpty()) return null;
        for (int k = 0; k < ORDER.length; k++) {
            String want = ORDER[(shot + k) % ORDER.length];
            for (Object[] p : points) {
                if (!p[0].equals(want)) continue;
                face(mage, (Vec3) p[1]);
                return want;
            }
        }
        return null;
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
