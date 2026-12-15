package dev.arcanum.irons.editorprobe;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.nativescalars.NativeScalarCatalog;
import dev.arcanum.irons.nativetuning.NativeTuningContext;
import dev.arcanum.irons.tuning.SpellParameters;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import io.redspace.ironsspellbooks.entity.mobs.SummonedHorse;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Development sourceSet only: exercises transformed native methods and real spawned entities. */
public final class NativeScalarRuntimeAcceptance {
    private static int assertions;
    private static JsonArray RESULTS = new JsonArray();
    private static final List<String> FAILURES = new ArrayList<>();

    public static void run(ServerLevel world) {
        assertions = 0;
        RESULTS = new JsonArray();
        FAILURES.clear();
        Path reference = Path.of(System.getProperty("arcanum.editorReferenceDir", "reference"));
        try {
            var inventory = JsonParser.parseString(Files.readString(reference.resolve("scalar-controls.json"))).getAsJsonObject();
            FakePlayer first = player(world, "ScalarProbeA"), other = player(world, "ScalarProbeB");
            int getterControls = 0;
            for (var entry : inventory.getAsJsonArray("spells")) {
                JsonObject spellInfo = entry.getAsJsonObject();
                String id = spellInfo.get("id").getAsString();
                AbstractSpell spell = SpellRegistry.getSpell(id);
                require(spell.getSpellId().equals(id), "registered native ID " + id);
                for (var ce : spellInfo.getAsJsonArray("controls")) {
                    JsonObject control = ce.getAsJsonObject();
                    String kind = control.get("kind").getAsString();
                    if (!kind.equals("getter") && !kind.equals("lifecycle")) continue;
                    getterControls++;
                    String key = control.get("key").getAsString();
                    test(id + "/" + key + "/transformed-getter", () -> getter(spell, control, first, other));
                }
            }
            for (String id : List.of("abyssal_shroud", "evasion", "frostbite", "gluttony", "heartstop",
                    "oakskin", "planar_sight", "spider_aspect", "echoing_strikes")) {
                test(id + "/effect_duration/actual-effect", () -> duration(world, id));
            }
            for (String id : List.of("blood_slash", "lightning_lance", "magic_arrow", "magic_missile", "firebolt")) {
                test(id + "/damage/actual-projectile", () -> projectileDamage(world, id));
            }
            test("blood_needles/needle_count/actual-entities", () -> projectileCount(world));
            test("heal/healing/actual-health", () -> healing(world, "heal", 1.5));
            test("greater_heal/healing/actual-health", () -> healing(world, "greater_heal", .5));
            test("summon_horse/horse_power/actual-attributes", () -> horse(world));
            test("raise_dead/summon_count/actual-summons", () -> summonCount(world, "raise_dead"));
            test("summon_vex/summon_count/actual-summons", () -> summonCount(world, "summon_vex"));
            JsonObject result = new JsonObject();
            result.addProperty("result", FAILURES.isEmpty() ? "PASS" : "FAIL");
            result.addProperty("assertions", assertions);
            result.addProperty("getter_controls_exercised", getterControls);
            result.addProperty("actual_cast_cases", RESULTS.size() - getterControls);
            result.addProperty("scope", "Transformed native getters, frozen caster scope, actual effects/projectiles/heal/summon attributes; central lifecycle and remaining inline utility/raycast tests owned by integrator.");
            result.add("cases", RESULTS);
            Files.writeString(reference.resolve("scalar-runtime-acceptance.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result));
            LogUtils.getLogger().info("ARCANUM_SCALAR_RUNTIME_{} assertions={} getterControls={} failures={}",
                    FAILURES.isEmpty() ? "PASS" : "FAIL", assertions, getterControls, FAILURES);
            if (!FAILURES.isEmpty()) throw new IllegalStateException(String.join("; ", FAILURES));
        } catch (Exception failure) {
            throw new IllegalStateException("Native scalar runtime acceptance failed", failure);
        }
    }

    private static void getter(AbstractSpell spell, JsonObject c, FakePlayer caster, FakePlayer other) throws Exception {
        String key = c.get("key").getAsString(), name = c.get("method").getAsString(), descriptor = c.get("descriptor").getAsString();
        int level = Math.min(3, spell.getMaxLevel());
        Class<?>[] parameters = descriptor.startsWith("()") ? new Class<?>[0] : descriptor.startsWith("(IL")
                ? new Class<?>[]{int.class, LivingEntity.class} : new Class<?>[]{LivingEntity.class};
        Method method = find(spell.getClass(), name, parameters);
        method.setAccessible(true);
        Object[] firstArguments = parameters.length == 0 ? new Object[0] : parameters.length == 2 ? new Object[]{level, caster} : new Object[]{caster};
        Object[] otherArguments = parameters.length == 0 ? new Object[0] : parameters.length == 2 ? new Object[]{level, other} : new Object[]{other};
        double nativeValue = ((Number) method.invoke(spell, firstArguments)).doubleValue();
        double otherNative = ((Number) method.invoke(spell, otherArguments)).doubleValue();
        try (var ignored = NativeTuningContext.open(snapshot(caster, spell, key, 1.0, level))) {
            equal(nativeValue, ((Number) method.invoke(spell, firstArguments)).doubleValue(), "default keeps native " + key);
        }
        for (double factor : new double[]{c.get("min").getAsDouble(), c.get("max").getAsDouble()}) {
            try (var ignored = NativeTuningContext.open(snapshot(caster, spell, key, factor, level))) {
                double expected = nativeValue * factor;
                if (method.getReturnType() == int.class) {
                    if (c.get("mode").getAsString().equals("amplifier")) expected = Math.max(0, Math.min(Math.max(255, nativeValue), Math.round((nativeValue + 1) * factor) - 1));
                    else expected = Math.max(c.get("mode").getAsString().equals("count") ? 1 : 0,
                            Math.min(Math.max(c.get("absoluteCeiling").getAsDouble(), nativeValue), Math.round(expected)));
                }
                equal(expected, ((Number) method.invoke(spell, firstArguments)).doubleValue(), "real bound result " + key + " " + factor);
                if (parameters.length != 0) equal(otherNative, ((Number) method.invoke(spell, otherArguments)).doubleValue(), "other caster isolated " + key);
            }
            equal(nativeValue, ((Number) method.invoke(spell, firstArguments)).doubleValue(), "context closed " + key);
        }
    }

    private static void duration(ServerLevel world, String shortId) throws Exception {
        String id = "irons_spellbooks:" + shortId;
        AbstractSpell spell = SpellRegistry.getSpell(id);
        FakePlayer caster = player(world, "DurationProbe");
        cast(spell, caster, "effect_duration", 1, null);
        Map<String, Integer> before = durations(caster);
        require(!before.isEmpty(), id + " actually applied an effect");
        caster.removeAllEffects();
        cast(spell, caster, "effect_duration", 2, null);
        Map<String, Integer> after = durations(caster);
        require(before.keySet().equals(after.keySet()), id + " kept native effect IDs");
        before.forEach((effect, ticks) -> equal(ticks * 2., after.get(effect), id + " real duration " + effect));
        caster.removeAllEffects();
    }

    private static Map<String, Integer> durations(LivingEntity entity) {
        var values = new LinkedHashMap<String, Integer>();
        for (MobEffectInstance effect : entity.getActiveEffects()) values.put(BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value()).toString(), effect.getDuration());
        return values;
    }

    private static void projectileDamage(ServerLevel world, String shortId) throws Exception {
        AbstractSpell spell = SpellRegistry.getSpell("irons_spellbooks:" + shortId);
        FakePlayer caster = player(world, "ProjectileProbe");
        List<Entity> before = new ArrayList<>(), after = new ArrayList<>();
        try {
            cast(spell, caster, "damage", 1, before);
            cast(spell, caster, "damage", 1.5, after);
            var nativeProjectiles = before.stream().filter(e -> e instanceof AbstractMagicProjectile).map(e -> (AbstractMagicProjectile) e).toList();
            var tunedProjectiles = after.stream().filter(e -> e instanceof AbstractMagicProjectile).map(e -> (AbstractMagicProjectile) e).toList();
            require(!nativeProjectiles.isEmpty() && nativeProjectiles.size() == tunedProjectiles.size(), shortId + " actually spawned native projectiles");
            for (int i = 0; i < nativeProjectiles.size(); i++) equal(nativeProjectiles.get(i).getDamage() * 1.5, tunedProjectiles.get(i).getDamage(), shortId + " frozen entity damage");
        } finally { before.forEach(Entity::discard); after.forEach(Entity::discard); }
    }

    private static void projectileCount(ServerLevel world) throws Exception {
        AbstractSpell spell = SpellRegistry.getSpell("irons_spellbooks:blood_needles");
        FakePlayer caster = player(world, "NeedleProbe");
        List<Entity> before = new ArrayList<>(), after = new ArrayList<>();
        try {
            cast(spell, caster, "needle_count", 1, before);
            cast(spell, caster, "needle_count", 1.5, after);
            long a = before.stream().filter(e -> e instanceof AbstractMagicProjectile).count();
            long b = after.stream().filter(e -> e instanceof AbstractMagicProjectile).count();
            equal(5, a, "native five needles");
            equal(8, b, "edited count creates eight real needles");
        } finally { before.forEach(Entity::discard); after.forEach(Entity::discard); }
    }

    private static void healing(ServerLevel world, String shortId, double factor) throws Exception {
        AbstractSpell spell = SpellRegistry.getSpell("irons_spellbooks:" + shortId);
        FakePlayer caster = player(world, "HealProbe");
        caster.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        caster.setHealth(1);
        cast(spell, caster, "healing", 1, null);
        double before = caster.getHealth();
        caster.setHealth(1);
        cast(spell, caster, "healing", factor, null);
        double after = caster.getHealth();
        require(before > 1 && after > 1, "real health increased " + shortId);
        double expected = shortId.equals("greater_heal") ? 1 + caster.getMaxHealth() * factor : 1 + (before - 1) * factor;
        equal(expected, after, "actual tuned health " + shortId);
    }

    private static void horse(ServerLevel world) throws Exception {
        AbstractSpell spell = SpellRegistry.getSpell("irons_spellbooks:summon_horse");
        FakePlayer first = player(world, "HorseProbeA"), second = player(world, "HorseProbeB");
        List<Entity> before = new ArrayList<>(), after = new ArrayList<>();
        try {
            cast(spell, first, "horse_power", 1, before);
            cast(spell, second, "horse_power", 1.5, after);
            SummonedHorse a = before.stream().filter(e -> e instanceof SummonedHorse).map(e -> (SummonedHorse) e).findFirst().orElseThrow();
            SummonedHorse b = after.stream().filter(e -> e instanceof SummonedHorse).map(e -> (SummonedHorse) e).findFirst().orElseThrow();
            equal(a.getAttributeValue(Attributes.MOVEMENT_SPEED) * 1.5, b.getAttributeValue(Attributes.MOVEMENT_SPEED), "horse real speed");
            equal(a.getAttributeValue(Attributes.JUMP_STRENGTH) * 1.5, b.getAttributeValue(Attributes.JUMP_STRENGTH), "horse real jump");
            equal(a.getMaxHealth() * 1.5, b.getMaxHealth(), "horse real health");
        } finally { before.forEach(Entity::discard); after.forEach(Entity::discard); }
    }

    private static void summonCount(ServerLevel world, String shortId) throws Exception {
        AbstractSpell spell = SpellRegistry.getSpell("irons_spellbooks:" + shortId);
        List<Entity> before = new ArrayList<>(), after = new ArrayList<>();
        try {
            cast(spell, player(world, "SummonProbeA"), "summon_count", 1, before);
            cast(spell, player(world, "SummonProbeB"), "summon_count", 1.5, after);
            long a = before.stream().filter(e -> e instanceof IMagicSummon).count();
            long b = after.stream().filter(e -> e instanceof IMagicSummon).count();
            require(a > 0, shortId + " real summons spawned");
            equal(Math.round(a * 1.5), b, shortId + " real summon count edited");
        } finally { before.forEach(Entity::discard); after.forEach(Entity::discard); }
    }

    private static void cast(AbstractSpell spell, FakePlayer caster, String key, double factor, List<Entity> spawned) {
        int level = Math.min(3, spell.getMaxLevel());
        Consumer<EntityJoinLevelEvent> listener = event -> { if (spawned != null && event.getLevel() == caster.level()) spawned.add(event.getEntity()); };
        if (spawned != null) NeoForge.EVENT_BUS.addListener(listener);
        try (var ignored = NativeTuningContext.open(snapshot(caster, spell, key, factor, level))) {
            spell.onCast(caster.level(), level, caster, CastSource.SPELLBOOK, MagicData.getPlayerMagicData(caster));
        } finally { if (spawned != null) NeoForge.EVENT_BUS.unregister(listener); }
    }

    private static TuningCastSnapshot snapshot(FakePlayer caster, AbstractSpell spell, String key, double value, int level) {
        var values = new LinkedHashMap<>(NativeScalarCatalog.defaults(spell.getSpellId()));
        values.put(key, value);
        return new TuningCastSnapshot(UUID.randomUUID(), caster.getUUID(), UUID.randomUUID(), 0,
                spell.getSpellResource(), level, new SpellParameters(values), 1);
    }

    private static FakePlayer player(ServerLevel world, String name) {
        FakePlayer player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), name));
        var at = world.getSharedSpawnPos().above(20);
        world.getChunkAt(at);
        player.setPos(at.getX() + .5, at.getY(), at.getZ() + .5);
        player.getAttribute(AttributeRegistry.SPELL_POWER).setBaseValue(2);
        MagicData.getPlayerMagicData(player).setServerPlayer(player);
        return player;
    }

    private static Method find(Class<?> cls, String name, Class<?>[] arguments) throws NoSuchMethodException {
        for (Class<?> at = cls; at != null; at = at.getSuperclass()) {
            try { return at.getDeclaredMethod(name, arguments); } catch (NoSuchMethodException absent) { /* inherited native utility */ }
        }
        throw new NoSuchMethodException(name);
    }

    private static void test(String name, ThrowingRunnable action) {
        JsonObject result = new JsonObject(); result.addProperty("case", name);
        try { action.run(); result.addProperty("result", "PASS"); }
        catch (Throwable failure) { String why = failure.toString(); FAILURES.add(name + ": " + why); result.addProperty("result", "FAIL"); result.addProperty("error", why); }
        RESULTS.add(result);
    }
    private static void equal(double expected, double actual, String message) { require(Math.abs(expected - actual) <= Math.max(.00001, Math.abs(expected) * .00001), message + " expected=" + expected + " actual=" + actual); }
    private static void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); assertions++; }
    private interface ThrowingRunnable { void run() throws Exception; }
    private NativeScalarRuntimeAcceptance() { }
}
