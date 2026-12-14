package dev.aetherfall.lwe.beast;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reconhece as feras grandes do Ice and Fire pelo nome da criatura (sem carregar nenhuma classe do mod: funciona,
 * e não faz nada, sem ele instalado). Nomes conferidos no jar IceAndFireCE 2.0-beta.16 do pack em 2026-12-14.
 *
 * <p>O que cada família faz em números está em {@code sim.threat.BeastKind}.
 */
public final class Beasts {
    private Beasts() {}

    static final String IAF = "iceandfire";

    /** Criatura → família. */
    static final Map<String, String> FAMILY = Map.ofEntries(
            Map.entry("fire_dragon", "dragon"), Map.entry("ice_dragon", "dragon"), Map.entry("lightning_dragon", "dragon"),
            Map.entry("black_frost_dragon", "dragon"),
            Map.entry("troll", "troll"), Map.entry("cyclops", "cyclops"), Map.entry("hydra", "hydra"), Map.entry("gorgon", "gorgon"),
            Map.entry("dread_knight", "dread"), Map.entry("dread_lich", "dread"), Map.entry("dread_queen", "dread"),
            Map.entry("dread_thrall", "dread"), Map.entry("dread_ghoul", "dread"), Map.entry("dread_beast", "dread"),
            Map.entry("dread_scuttler", "dread"),
            Map.entry("sea_serpent", "sea_serpent"), Map.entry("siren", "siren"));

    /** Estrutura do Ice and Fire → família da fera que mora nela. */
    static final Map<String, String> LAIRS = Map.ofEntries(
            Map.entry("fire_dragon_cave", "dragon"), Map.entry("ice_dragon_cave", "dragon"), Map.entry("lightning_dragon_cave", "dragon"),
            Map.entry("fire_dragon_roost", "dragon"), Map.entry("ice_dragon_roost", "dragon"), Map.entry("lightning_dragon_roost", "dragon"),
            Map.entry("cyclops_cave", "cyclops"), Map.entry("hydra_cave", "hydra"), Map.entry("gorgon_temple", "gorgon"),
            Map.entry("mausoleum", "dread"), Map.entry("siren_island", "siren"));

    public static Optional<String> family(EntityType<?> type) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (id == null || !IAF.equals(id.getNamespace())) return Optional.empty();
        return Optional.ofNullable(FAMILY.get(id.getPath()));
    }

    public static Optional<String> family(Entity e) {
        return family(e.getType());
    }

    public static Optional<String> lairFamily(ResourceLocation structure) {
        if (structure == null || !IAF.equals(structure.getNamespace())) return Optional.empty();
        return Optional.ofNullable(LAIRS.get(structure.getPath()));
    }

    public static boolean isDragon(Entity e) {
        return family(e).filter("dragon"::equals).isPresent();
    }

    /**
     * Fera acordada e solta, que a vila deve temer: viva, não domada por ninguém e não dormindo (quem mexe com dragão
     * dormindo no ninho acorda o dragão: os guardas deixam quieto).
     */
    public static boolean active(LivingEntity e) {
        if (!e.isAlive() || family(e).isEmpty()) return false;
        if (e instanceof TamableAnimal t && t.isTame()) return false;
        if (e.isSleeping() || call(e, "isSleeping")) return false;
        return !call(e, "isModelDead");
    }

    /**
     * Para {@code CivilianBody.isThreat} (quem os guardas atacam e de quem se foge de perto). Dragões e serpentes não
     * são "monstros" no Minecraft (são animais), então nada os tratava como perigo.
     *
     * <p>Dragão só é inimigo quando está <b>agressivo</b>: com alvo, carregando presa (ovelha roubada) ou atacando um
     * tesouro. Na versão do pack (Ice and Fire "hiro"), o dragão selvagem só briga com motivo; um dragão passando
     * calmo faz o sino tocar e o povo se esconder, mas os guardas não o provocam (atirar nele daria o motivo).
     */
    public static boolean isThreat(LivingEntity e) {
        return hostile(e);
    }

    /** Fera acordada e, se for dragão, agressiva agora (ver {@link #isThreat}). */
    public static boolean hostile(LivingEntity e) {
        if (!active(e)) return false;
        if (!isDragon(e)) return true;
        if (e instanceof net.minecraft.world.entity.Mob m && m.getTarget() != null && m.getTarget().isAlive()) return true;
        if (invoke(e, "getHiroCarriedPrey") != null) return true;        // levando uma ovelha nas garras
        Object mode = field(e, "hiroEcologyMode");                        // conferido no fonte do pack (HiroDragonEcologyManager)
        return "young_raid".equals(mode) || "hoard_attack".equals(mode);
    }

    private static final Map<String, Optional<java.lang.reflect.Field>> FIELDS = new ConcurrentHashMap<>();

    private static Object field(Object o, String name) {
        Optional<java.lang.reflect.Field> f = FIELDS.computeIfAbsent(o.getClass().getName() + "." + name, k -> {
            try {
                return Optional.of(o.getClass().getField(name));
            } catch (NoSuchFieldException ex) {
                return Optional.empty(); // Ice and Fire sem as mudanças "hiro"
            }
        });
        try {
            return f.isPresent() ? f.get().get(o) : null;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }

    /** Tamanho da fera em relação ao comum (dragão: estágio 1 a 5 ÷ 3). */
    public static float power(LivingEntity e) {
        if (!isDragon(e)) return 1f;
        Object stage = invoke(e, "getDragonStage");
        return stage instanceof Integer i ? Math.max(0.3f, i / 3f) : 1f;
    }

    // ------------------------------------------------------------------ reflexão (métodos públicos do Ice and Fire)

    private static final Map<String, Optional<Method>> METHODS = new ConcurrentHashMap<>();

    private static Object invoke(Object o, String name) {
        Optional<Method> m = METHODS.computeIfAbsent(o.getClass().getName() + "#" + name, k -> {
            try {
                return Optional.of(o.getClass().getMethod(name));
            } catch (NoSuchMethodException ex) {
                return Optional.empty();
            }
        });
        if (m.isEmpty()) return null;
        try {
            return m.get().invoke(o);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }

    private static boolean call(Object o, String name) {
        return Boolean.TRUE.equals(invoke(o, name));
    }

    /** Nome da fera para mensagens ("dragão de fogo", "troll"...). */
    public static String label(Optional<dev.aetherfall.lwe.sim.id.Key> type, String family) {
        String path = type.map(dev.aetherfall.lwe.sim.id.Key::path).orElse("");
        return switch (path) {
            case "fire_dragon" -> "dragão de fogo";
            case "ice_dragon" -> "dragão de gelo";
            case "lightning_dragon" -> "dragão do raio";
            case "black_frost_dragon" -> "dragão da geada negra";
            default -> dev.aetherfall.lwe.sim.threat.BeastKind.of(family).map(dev.aetherfall.lwe.sim.threat.BeastKind::name).orElse(family);
        };
    }
}
