package dev.aetherfall.lwe.combat;

import dev.aetherfall.lwe.entity.CivilianBody;
import dev.aetherfall.lwe.sim.id.Key;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * O que os magos avisam aos aliados (pedido do dono: "os aliados se preparar para trabalhar junto com as magias dos
 * magos"):
 * <ul>
 *   <li><b>zona de perigo</b>: onde a magia de área do mago vai cair. Aliado dentro sai (busca cobertura) e a linha
 *       espera a magia cair antes de avançar;</li>
 *   <li><b>presa</b>: o inimigo que o mago prendeu, gelou ou deixou lento. O grupo vai todo nele.</li>
 * </ul>
 */
public final class MagicZones {
    public record Zone(Key faction, Vec3 center, double radius, long until, String caster) {}

    public record Prey(Key faction, LivingEntity target, long until, String caster) {}

    private static final Map<ServerLevel, List<Zone>> ZONES = new WeakHashMap<>();
    private static final Map<ServerLevel, List<Prey>> PREY = new WeakHashMap<>();

    private MagicZones() {}

    public static void zone(ServerLevel level, Key faction, Vec3 center, double radius, long until, String caster) {
        List<Zone> z = ZONES.computeIfAbsent(level, l -> new ArrayList<>());
        z.removeIf(x -> x.until < level.getGameTime());
        z.add(new Zone(faction, center, radius, until, caster));
    }

    public static void prey(ServerLevel level, Key faction, LivingEntity target, long until, String caster) {
        List<Prey> p = PREY.computeIfAbsent(level, l -> new ArrayList<>());
        p.removeIf(x -> x.until < level.getGameTime() || !x.target.isAlive());
        p.add(new Prey(faction, target, until, caster));
    }

    /** Zona de magia da própria facção em que este NPC está dentro (ele deve sair). */
    @Nullable
    public static Zone inside(CivilianBody b) {
        if (!(b.level() instanceof ServerLevel level)) return null;
        Key f = b.persona().flatMap(p -> p.faction()).orElse(null);
        if (f == null) return null;
        long now = level.getGameTime();
        for (Zone z : ZONES.getOrDefault(level, List.of()))
            if (z.until >= now && z.faction.equals(f) && z.center.distanceToSqr(b.position()) < z.radius * z.radius) return z;
        return null;
    }

    /** Zona de magia da facção perto de {@code at} (a linha espera a magia cair antes de avançar). */
    @Nullable
    public static Zone near(ServerLevel level, Key faction, Vec3 at, double extra) {
        long now = level.getGameTime();
        for (Zone z : ZONES.getOrDefault(level, List.of()))
            if (z.until >= now && z.faction.equals(faction) && z.center.distanceTo(at) < z.radius + extra) return z;
        return null;
    }

    /** A presa marcada pelos magos da facção (viva e ainda presa). */
    @Nullable
    public static Prey prey(ServerLevel level, Key faction) {
        long now = level.getGameTime();
        for (Prey p : PREY.getOrDefault(level, List.of()))
            if (p.until >= now && p.faction.equals(faction) && p.target.isAlive()) return p;
        return null;
    }
}
