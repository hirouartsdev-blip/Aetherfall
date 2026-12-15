package dev.aetherfall.lwe.sim.combat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Como o mago NPC usa cada magia na luta (pedido do dono, 2026-12-15: "eles podem usar todas as magias do Iron's
 * Spells [...] sem ferir os aliados. E os aliados se preparar para trabalhar junto com as magias dos magos").
 *
 * <p>Cada magia tem um jeito ({@link Kind}), um alcance e, se for de área, um raio. Com isso o mago sabe quando ela serve
 * (o alvo está perto? há aliados no caminho ou na explosão?) e os aliados sabem onde não ficar. Sem Minecraft:
 * testável. As do Iron's Spells 3.16 estão na tabela; magias de outros mods (addons) ganham o jeito pelo nome.
 */
public final class SpellUse {
    public enum Kind {
        /** Projétil ou raio em linha reta: precisa de linha livre até o alvo. */
        BOLT,
        /** Explode ou cai em área no alvo: ninguém nosso a menos de {@code radius} do alvo. */
        AREA_TARGET,
        /** Área em volta do próprio mago: ninguém nosso a menos de {@code radius} dele; inimigo dentro. */
        AREA_SELF,
        /** Cone na frente do mago (sopro, onda): ninguém nosso no cone. */
        CONE,
        /** Golpe mágico de perto: alvo a até {@code range}. */
        MELEE,
        /** Prende, gela, deixa lento: o alvo vira presa para os aliados. */
        CONTROL,
        /** Invoca ajudantes. */
        SUMMON,
        /** Proteção ou reforço no próprio mago. */
        SELF_BUFF,
        /** Reforço ou cura num aliado (o mago olha para ele). */
        ALLY_BUFF,
        /** Reforço ou cura em área, nos aliados em volta do mago. */
        ALLY_AREA,
        /** Fuga: teleporte, passo rápido (quando o inimigo chega perto). */
        ESCAPE,
        /** Não serve para o NPC (bolsa, dimensão de bolso, portal, cavar, montaria...). */
        NEVER
    }

    /** Jeito, alcance (blocos) e raio da área (blocos; 0 se não tem). */
    public record Use(Kind kind, double range, double radius) {
        public boolean hurtsArea() {
            return kind == Kind.AREA_TARGET || kind == Kind.AREA_SELF || kind == Kind.CONE;
        }

        public boolean offensive() {
            return kind == Kind.BOLT || hurtsArea() || kind == Kind.MELEE || kind == Kind.CONTROL;
        }
    }

    private static final Map<String, Use> TABLE = new HashMap<>();

    private static void put(Kind k, double range, double radius, String... names) {
        for (String n : names) TABLE.put("irons_spellbooks:" + n, new Use(k, range, radius));
    }

    static {
        put(Kind.BOLT, 24, 0, "firebolt", "fire_arrow", "icicle", "magic_missile", "magic_arrow", "eldritch_blast",
                "blood_needles", "poison_arrow", "guiding_bolt", "lightning_lance", "wither_skull", "snowball",
                "ray_of_frost", "ray_of_siphoning", "soulfire_ray", "sunbeam", "acid_orb", "ball_lightning",
                "chain_lightning", "electrocute", "flaming_barrage", "arrow_volley", "wisp", "firefly_swarm", "gust",
                "sonic_boom", "devour", "throw");
        put(Kind.AREA_TARGET, 28, 4, "fireball", "magma_bomb", "lob_creeper", "chain_creeper", "poison_splash", "starfall",
                "lightning_bolt", "divine_smite", "earthquake", "gravity_fissure", "black_hole", "ice_spikes",
                "sculk_tentacles", "void_tentacles", "blizzard", "thunderstorm", "fang_strike", "blaze_storm",
                "raise_hell", "scorch", "wall_of_fire", "volt_strike", "firecracker", "blight", "acupuncture");
        put(Kind.AREA_SELF, 0, 5, "frostwave", "shockwave", "heat_surge", "fang_swirl", "stomp", "ascension");
        put(Kind.CONE, 8, 3, "fire_breath", "dragon_breath", "poison_breath", "cone_of_cold");
        put(Kind.MELEE, 4, 0, "flaming_strike", "blood_slash", "shadow_slash", "spectral_hammer", "burning_dash");
        put(Kind.CONTROL, 20, 0, "root", "slow", "arcane_shackle", "ice_tomb", "frostbite", "heartstop", "counterspell");
        put(Kind.SUMMON, 0, 0, "summon_vex", "summon_polar_bear", "raise_dead", "summon_swords", "fang_ward");
        put(Kind.SELF_BUFF, 0, 0, "shield", "oakskin", "evasion", "abyssal_shroud", "charge", "haste", "spider_aspect",
                "echoing_strikes", "heal", "greater_heal", "ice_block", "gluttony", "scapegoat", "sacrifice");
        put(Kind.ALLY_BUFF, 16, 0, "blessing_of_life", "cleanse");
        put(Kind.ALLY_AREA, 0, 6, "fortify", "healing_circle", "cloud_of_regeneration");
        put(Kind.ESCAPE, 0, 0, "teleport", "frost_step", "blood_step", "thunder_step", "angel_wing");
        put(Kind.NEVER, 0, 0, "pocket_dimension", "summon_ender_chest", "portal", "recall", "telekinesis", "planar_sight",
                "touch_dig", "summon_horse", "invisibility", "wololo", "none");
    }

    private SpellUse() {}

    /** Jeito da magia {@code id} (ex.: "irons_spellbooks:fireball"); pela tabela ou, se não está nela, pelo nome. */
    public static Use of(String id) {
        Use u = TABLE.get(id);
        if (u != null) return u;
        String n = id.substring(id.indexOf(':') + 1);
        if (has(n, "pocket", "ender_chest", "portal", "recall", "telekinesis", "sight", "dig", "horse", "mount",
                "invisib", "inventory", "bag", "storage")) return new Use(Kind.NEVER, 0, 0);
        // Golem (Aether Golems): comandar, despertar e o núcleo só servem com golem próprio; quem cuida disso é a
        // golemancia, não a escolha comum de magia.
        if (n.startsWith("command_") || n.startsWith("awaken") || n.equals("golem_core")) return new Use(Kind.NEVER, 0, 0);
        if (has(n, "levitat")) return new Use(Kind.CONTROL, 20, 0);
        if (has(n, "teleport", "_step", "blink", "wing", "dash", "leap")) return new Use(Kind.ESCAPE, 0, 0);
        if (has(n, "summon", "raise", "conjure", "minion")) return new Use(Kind.SUMMON, 0, 0);
        if (has(n, "heal", "bless", "regen", "fortif", "cure", "cleanse")) return new Use(Kind.ALLY_AREA, 0, 6);
        if (has(n, "shield", "ward", "skin", "armor", "shroud", "haste", "aspect")) return new Use(Kind.SELF_BUFF, 0, 0);
        if (has(n, "root", "slow", "shackle", "tomb", "freeze", "stun", "bind")) return new Use(Kind.CONTROL, 20, 0);
        if (has(n, "breath", "cone", "spray")) return new Use(Kind.CONE, 8, 3);
        if (has(n, "wave", "nova", "surge", "stomp", "swirl")) return new Use(Kind.AREA_SELF, 0, 5);
        if (has(n, "storm", "rain", "fall", "meteor", "bomb", "ball", "quake", "explos", "hole", "spikes", "tentacle", "wall"))
            return new Use(Kind.AREA_TARGET, 28, 4);
        if (has(n, "strike", "slash", "hammer", "smash")) return new Use(Kind.MELEE, 4, 0);
        return new Use(Kind.BOLT, 24, 0);
    }

    private static boolean has(String n, String... words) {
        for (String w : words) if (n.contains(w)) return true;
        return false;
    }

    // ------------------------------------------------------------------ sem ferir aliados

    /** Um ponto no plano (x, z) e a altura, para as contas. */
    public record P(double x, double y, double z) {
        double dist(P o) {
            return Math.sqrt((x - o.x) * (x - o.x) + (y - o.y) * (y - o.y) + (z - o.z) * (z - o.z));
        }
    }

    /**
     * A magia pode ser lançada agora sem pegar aliado e servindo para alguma coisa?
     *
     * @param mage    onde está o mago
     * @param target  o alvo (inimigo; para reforço em aliado, o aliado)
     * @param allies  onde estão os aliados (sem o mago)
     * @param enemies onde estão os inimigos por perto
     */
    public static boolean safe(Use u, P mage, P target, List<P> allies, List<P> enemies) {
        double d = mage.dist(target);
        switch (u.kind()) {
            case NEVER:
                return false;
            case BOLT:
            case CONTROL:
                return d <= u.range() + 2 && !blocks(mage, target, allies, 1.0);
            case AREA_TARGET:
                if (d > u.range() + 2 || d < u.radius() + 2) return false;    // longe demais, ou cai em cima do mago
                for (P a : allies) if (a.dist(target) < u.radius() + 1.5) return false;
                return true;
            case AREA_SELF: {
                for (P a : allies) if (a.dist(mage) < u.radius() + 1) return false;
                int inside = 0;
                for (P e : enemies) if (e.dist(mage) < u.radius()) inside++;
                return inside > 0;
            }
            case CONE: {
                if (d > u.range()) return false;
                for (P a : allies) if (inCone(mage, target, a, u.range() + 1, 35)) return false;
                return true;
            }
            case MELEE:
                return d <= u.range() + 1;
            case ESCAPE: {
                for (P e : enemies) if (e.dist(mage) < 5) return true;   // só quando o inimigo chegou perto
                return false;
            }
            case ALLY_BUFF:
                return d <= u.range();
            case ALLY_AREA: {
                int near = 0;
                for (P a : allies) if (a.dist(mage) < u.radius()) near++;
                return near >= 1;
            }
            default:
                return true;
        }
    }

    /** Algum aliado na linha do mago até o alvo (até {@code width} de lado). */
    static boolean blocks(P from, P to, List<P> allies, double width) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double len2 = dx * dx + dy * dy + dz * dz;
        if (len2 < 1e-6) return false;
        for (P a : allies) {
            double t = ((a.x - from.x) * dx + (a.y - from.y) * dy + (a.z - from.z) * dz) / len2;
            if (t <= 0.05 || t >= 1) continue;
            double cx = from.x + dx * t - a.x, cy = from.y + dy * t - a.y, cz = from.z + dz * t - a.z;
            if (Math.sqrt(cx * cx + cy * cy + cz * cz) < width) return true;
        }
        return false;
    }

    /** {@code p} está no cone que sai de {@code from} na direção de {@code to}, até {@code range}, com meia-abertura em graus. */
    static boolean inCone(P from, P to, P p, double range, double halfDeg) {
        double ax = to.x - from.x, az = to.z - from.z, bx = p.x - from.x, bz = p.z - from.z;
        double la = Math.hypot(ax, az), lb = Math.hypot(bx, bz);
        if (lb > range || lb < 1e-6 || la < 1e-6) return false;
        double cos = (ax * bx + az * bz) / (la * lb);
        return cos >= Math.cos(Math.toRadians(halfDeg));
    }

    /**
     * Onde a magia vai cair (para os aliados saírem de lá e o avanço esperar): o centro e o raio do perigo; nulo se não
     * há área.
     */
    public static double[] dangerZone(Use u, P mage, P target) {
        return switch (u.kind()) {
            case AREA_TARGET -> new double[] {target.x, target.y, target.z, u.radius() + 1.5};
            case AREA_SELF -> new double[] {mage.x, mage.y, mage.z, u.radius() + 1};
            case CONE -> new double[] {(mage.x + target.x) / 2, (mage.y + target.y) / 2, (mage.z + target.z) / 2, u.range() / 2 + 1};
            default -> null;
        };
    }
}
