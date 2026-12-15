package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.item.ArcanumItems;
import dev.arcanum.irons.nativeaddons.NativeAddonCatalog;
import dev.arcanum.irons.nativetuning.NativeTuningCasts;
import dev.arcanum.irons.nativetuning.NativeTuningContext;
import dev.arcanum.irons.tuning.ArcanumTuningComponents;
import dev.arcanum.irons.tuning.SpellParameters;
import dev.arcanum.irons.tuning.TuningCastSnapshot;
import dev.arcanum.irons.tuning.TuningCatalog;
import dev.arcanum.irons.tuning.TuningService;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.util.Utils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** Development-only physical server checks; never bundled in the published main JAR. */
public final class NativeAddonRuntimeAcceptance {
    private static int assertions;
    private static int hooked;
    private static int physicalSpellTests;
    private static int serial;

    public static void run(ServerLevel world) {
        assertions = 0; hooked = 0; physicalSpellTests = 0; serial = 0;
        verifyAllHooksLoaded();
        testWindJump(world);
        testTornado(world);
        testAlmightyPush(world);
        testWindBlade(world);
        testTailwind(world);
        testAeropic(world);
        testIronSlash(world);
        testMaelstrom(world);
        verifyIronsableScalarGetters(world);
        LogUtils.getLogger().info("ARCANUM_ADDON_RUNTIME PASS hooks={} registeredSpells=15 physicalSpellTests={} assertions={} shipPhysics=false visual=false",
                hooked, physicalSpellTests, assertions);
    }

    private static void verifyAllHooksLoaded() {
        for (String id : NativeAddonCatalog.spellIds()) {
            AbstractSpell spell = spell(id);
            require(spell.getSpellId().equals(id), "registered addon spell " + id);
            Class<?> target = id.equals("ironsable:puppet_chains")
                    ? type("com.ironsable.core.ChainRules") : spell.getClass();
            for (var control : NativeAddonCatalog.controls(id)) {
                require(Arrays.stream(target.getDeclaredMethods()).anyMatch(method ->
                                method.getName().contains("arcanum$" + control.key())),
                        "Mixin applied real hook " + id + "/" + control.key());
                hooked++;
            }
        }
        require(hooked == 34, "All thirty-four addon hooks actually transformed");
    }

    private static void testWindJump(ServerLevel world) {
        try (Fixture f = fixture(world, "wind_spellbooks:wind_jump", Map.of("jump_strength", 2., "slow_fall_duration", 2.))) {
            double jump = getter(f.spell, "getJumpStrength", f.player);
            int fall = (int) getter(f.spell, "getFloatDuration", f.player);
            f.cast();
            close(f.player.getDeltaMovement().z, jump * 2, "Wind Jump horizontal physical impulse");
            close(f.player.getDeltaMovement().y, jump * 10, "Wind Jump vertical physical impulse");
            require(f.player.getEffect(MobEffects.SLOW_FALLING).getDuration() == fall * 2,
                    "Wind Jump actual slow-fall duration");
            physicalSpellTests++;
        }
    }

    private static void testTornado(ServerLevel world) {
        try (Fixture f = fixture(world, "wind_spellbooks:tornado", Map.of("tornado_radius", 2., "tornado_damage", 2., "tornado_duration", 2.))) {
            double radius = getter(f.spell, "getRadius", f.player);
            double damage = getter(f.spell, "getDamage", f.player);
            int duration = (int) getter(f.spell, "getDuration", null);
            f.cast();
            Entity entity = f.spawned(".tornado.TornadoEntity");
            close(number(entity, "getRadius"), radius * 2, "Tornado real area radius");
            close(number(entity, "getDamage"), damage * 2, "Tornado real captured damage");
            require(number(entity, "getSyncedDuration") == duration * 2, "Tornado captured synced duration");
            require(((Number) field(entity, "duration")).intValue() == duration * 2, "Tornado server lifetime field");
            f.editDefaults();
            close(number(entity, "getRadius"), radius * 2, "Existing tornado keeps frozen radius after book edit");
            close(number(entity, "getDamage"), damage * 2, "Existing tornado keeps frozen damage after book edit");
            require(number(entity, "getSyncedDuration") == duration * 2, "Existing tornado keeps frozen lifetime");
            physicalSpellTests++;
        }
    }

    private static void testAlmightyPush(ServerLevel world) {
        try (Fixture f = fixture(world, "wind_spellbooks:almighty_push", Map.of("field_radius", 2., "push_strength", 2., "field_duration", 2.))) {
            double radius = getter(f.spell, "getRange", f.player);
            double strength = getter(f.spell, "getStrength", f.player);
            int duration = (int) getter(f.spell, "getDuration", null);
            f.cast();
            Entity entity = f.spawned(".almighty_push.AlmightyPushEntity");
            close(number(entity, "getRadius"), radius * 2, "Almighty Push real radius");
            close(((Number) field(entity, "strength")).doubleValue(), strength * 2, "Almighty Push captured force");
            require(number(entity, "getLifetime") == duration * 2, "Almighty Push captured lifetime");
            f.editDefaults();
            require(number(entity, "getLifetime") == duration * 2, "Existing push keeps captured lifetime after edit");
            close(((Number) field(entity, "strength")).doubleValue(), strength * 2, "Existing push keeps captured force");
            physicalSpellTests++;
        }
    }

    private static void testWindBlade(ServerLevel world) {
        try (Fixture f = fixture(world, "wind_spellbooks:wind_blade", Map.of("damage", 2.))) {
            double damage = getter(f.spell, "getDamage", f.player);
            f.cast();
            Entity entity = f.spawned(".wind_blade.WindBladeProjectile");
            close(number(entity, "getDamage"), damage * 2, "Wind Blade real projectile damage");
            FakePlayer other = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "AddonOther"));
            double otherDamage = getter(f.spell, "getDamage", other);
            try (var ignored = NativeTuningContext.open(f.snapshot)) {
                close(getter(f.spell, "getDamage", other), otherDamage, "Another caster never inherits book damage");
                close(getter(f.spell, "getDamage", f.player), damage * 2, "Frozen getter scope stays bound to its caster");
            }
            // A native scroll callback entered from an outer BOOK scope must get defaults.
            try (var ignored = NativeTuningContext.open(f.snapshot)) {
                f.spell.onCast(world, 1, f.player, CastSource.SCROLL, f.magic);
            }
            Entity scroll = f.entities.stream().filter(candidate -> candidate.getClass().getName().endsWith(".wind_blade.WindBladeProjectile"))
                    .reduce((first, second) -> second).orElseThrow();
            require(scroll != entity, "Native scroll creates its own effect");
            close(number(scroll, "getDamage"), damage, "Scroll callback masks unrelated BOOK multiplier scope");
            f.editDefaults();
            close(number(entity, "getDamage"), damage * 2, "Existing blade damage stays frozen");
            physicalSpellTests++;
        }
    }

    private static void testTailwind(ServerLevel world) {
        try (Fixture f = fixture(world, "wind_spellbooks:tailwind", Map.of("effect_duration", 2.))) {
            double power = f.spell.getSpellPower(1, f.player);
            f.cast();
            var holder = BuiltInRegistries.MOB_EFFECT.getHolder(id("wind_spellbooks:tailwind")).orElseThrow();
            var effect = f.player.getEffect(holder);
            require(effect != null && effect.getDuration() == (int) (power * 40), "Tailwind actual effect duration");
            require(effect.getAmplifier() == 0, "Tailwind preserves original level bonus");
            f.editDefaults();
            require(effect.getDuration() == (int) (power * 40), "Existing Tailwind duration stays frozen");
            physicalSpellTests++;
        }
    }

    private static void testAeropic(ServerLevel world) {
        try (Fixture f = fixture(world, "wind_spellbooks:aeropic", Map.of("damage", 2., "dash_strength", 2.))) {
            double power = f.spell.getSpellPower(1, f.player);
            double damage = getter(f.spell, "getDamage", f.player);
            f.cast();
            close(f.player.getDeltaMovement().z, .75 * 6 * (15 + power) / 20,
                    "Aeropic actual directional launch velocity");
            var holder = BuiltInRegistries.MOB_EFFECT.getHolder(id("wind_spellbooks:acrobatics")).orElseThrow();
            var effect = f.player.getEffect(holder);
            require(effect != null && effect.getAmplifier() == (int) (damage * 2), "Aeropic actual acrobatics damage amplifier");
            require(!f.magic.getPlayerRecasts().hasRecastForSpell(f.spell.getSpellId()),
                    "Aeropic informational getter does not fabricate recast mechanics");
            physicalSpellTests++;
        }
    }

    private static void testIronSlash(ServerLevel world) {
        try (Fixture f = fixture(world, "wind_spellbooks:iron_slash", Map.of("dash_distance", 2., "damage", 2.))) {
            double distance = getter(f.spell, "getDistance", f.player);
            double damage = getter(f.spell, "getDamage", f.player);
            f.cast();
            Entity entity = f.spawned(".iron_slash.IronSlashEntity");
            Vec3 start = (Vec3) invoke(entity, "getStart");
            Vec3 end = (Vec3) invoke(entity, "getEnd");
            close(start.distanceTo(end), distance * 2, "Iron Slash actual attack segment length");
            close(((Number) field(entity, "damage")).doubleValue(), damage * 2, "Iron Slash actual attack damage");
            f.editDefaults();
            close(start.distanceTo((Vec3) invoke(entity, "getEnd")), distance * 2, "Existing slash segment stays frozen");
            physicalSpellTests++;
        }
    }

    private static void testMaelstrom(ServerLevel world) {
        double original = maelstromImpulse(world, 1, 1, 5);
        double stronger = maelstromImpulse(world, 1, 2, 5);
        require(original > 0, "Maelstrom actually pulls a living Pig");
        close(stronger, original * 2, "Maelstrom actual creature impulse doubles once");
        close(maelstromImpulse(world, 1, 1, 18), 0, "Pig outside original Maelstrom range stays still");
        require(maelstromImpulse(world, 2, 1, 18) > 0, "Extended Maelstrom range actually reaches distant Pig");
        physicalSpellTests++;
    }

    private static double maelstromImpulse(ServerLevel world, double range, double pull, double distance) {
        try (Fixture f = fixture(world, "ironsable:maelstrom", Map.of("pull_range", range, "entity_pull", pull))) {
            Pig pig = EntityType.PIG.create(world);
            require(pig != null, "Create live test Pig");
            pig.setNoAi(true);
            pig.setNoGravity(true);
            pig.setPos(f.player.getX(), f.player.getY() + 1, f.player.getZ() + distance);
            world.getChunkAt(pig.blockPosition());
            require(world.addFreshEntity(pig), "Add Pig to actual server entity lookup");
            try {
                f.cast();
                return pig.getDeltaMovement().length();
            } finally { pig.discard(); }
        }
    }

    private static void verifyIronsableScalarGetters(ServerLevel world) {
        try (Fixture f = fixture(world, "ironsable:downburst", Map.of("field_radius", 2., "column_height", 2.))) {
            double radius = getter(f.spell, "radiusFor", null);
            double height = getter(f.spell, "columnHeightFor", null);
            TuningCastSnapshot snapshot = f.prepareOnly();
            try (var ignored = NativeTuningContext.open(snapshot)) {
                close(getter(f.spell, "radiusFor", null), radius * 2, "Downburst transformed server selection radius getter");
                close(getter(f.spell, "columnHeightFor", null), height * 2, "Downburst transformed server selection height getter");
            }
        }
        try (Fixture f = fixture(world, "ironsable:puppet_chains", Map.of("hold_duration", 2.))) {
            Method hold = method(type("com.ironsable.core.ChainRules"), "holdTicks", int.class);
            int original = ((Number) call(hold, null, 1)).intValue();
            TuningCastSnapshot snapshot = f.prepareOnly();
            try (var ignored = NativeTuningContext.open(snapshot)) {
                require(((Number) call(hold, null, 1)).intValue() == original * 2, "Chains transformed frozen capture duration getter");
                require(f.spell.getCastTime(1) == 20 + original * 2, "Chains native channel time tracks changed capture limit once");
            }
        }
    }

    private static Fixture fixture(ServerLevel world, String id, Map<String, Double> values) { return new Fixture(world, spell(id), values); }
    private static AbstractSpell spell(String id) { return SpellRegistry.getSpell(id); }
    private static ResourceLocation id(String id) { return ResourceLocation.parse(id); }

    private static final class Fixture implements AutoCloseable {
        final ServerLevel world;
        final FakePlayer player;
        final MagicData magic;
        final AbstractSpell spell;
        final ItemStack book;
        final List<Entity> entities = new ArrayList<>();
        final Consumer<EntityJoinLevelEvent> join;
        TuningCastSnapshot snapshot;

        Fixture(ServerLevel world, AbstractSpell spell, Map<String, Double> values) {
            this.world = world; this.spell = spell;
            player = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "AddonProbe" + (++serial)));
            var position = world.getSharedSpawnPos().offset(64 + serial * 8, 100, 64);
            world.getChunkAt(position);
            world.getChunkAt(position.offset(0, 0, 64));
            player.setPos(position.getX() + .5, position.getY(), position.getZ() + .5);
            player.setYRot(0); player.setXRot(0); player.setDeltaMovement(Vec3.ZERO);
            player.getAttribute(AttributeRegistry.MAX_MANA).setBaseValue(100000);
            magic = MagicData.getPlayerMagicData(player);
            magic.setServerPlayer(player); magic.setMana(50000);
            book = ArcanumItems.pilotGrimoire();
            var container = ISpellContainer.create(8, true, true).mutableCopy();
            require(container.addSpellAtIndex(spell, 1, 0, true), "Book accepts target native spell " + spell.getSpellId());
            ISpellContainer.set(book, container.toImmutable());
            var tuning = TuningService.initializeBook(book).withSpell(spell.getSpellResource(), new SpellParameters(values));
            book.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuning);
            Utils.setPlayerSpellbookStack(player, book);
            join = event -> { if (event.getLevel() == world && event.getEntity() != player) entities.add(event.getEntity()); };
            NeoForge.EVENT_BUS.addListener(join);
        }

        TuningCastSnapshot prepareOnly() {
            snapshot = NativeTuningCasts.prepare(player, spell, 1);
            return snapshot;
        }

        void cast() {
            require(spell.attemptInitiateCast(ItemStack.EMPTY, 1, world, player, CastSource.SPELLBOOK, false, "spellbook"),
                    "Actual native BOOK initiation " + spell.getSpellId());
            snapshot = TuningService.currentCast(player);
            require(snapshot != null && snapshot.playerId().equals(player.getUUID()), "Cast snapshot belongs to test caster");
            require(snapshot.bookId().equals(book.get(ArcanumTuningComponents.SPELL_TUNING.get()).bookId()), "Cast snapshot belongs to exact equipped book");
            require(snapshot.manaCost() == TuningCatalog.quote(spell.getSpellResource(), spell.getManaCost(1), snapshot.parameters()),
                    "Native addon snapshot carries server quote");
            float before = magic.getMana();
            while (magic.getCastDurationRemaining() > 0) magic.handleCastDuration();
            int[] events = {0};
            Consumer<SpellOnCastEvent> reentry = event -> {
                if (event.getEntity() != player) return;
                events[0]++;
                // Concrete addon overrides must reject both callbacks before payment.
                spell.onCast(world, 1, player, CastSource.SPELLBOOK, magic);
                spell.onCast(world, 1, player, CastSource.SCROLL, magic);
            };
            NeoForge.EVENT_BUS.addListener(reentry);
            try { spell.castSpell(world, 1, player, CastSource.SPELLBOOK, false); }
            finally { NeoForge.EVENT_BUS.unregister(reentry); }
            require(events[0] == 1, "One native addon cast event with reentrant callbacks rejected");
            NativeAddonRuntimeAcceptance.close(magic.getMana(), before - snapshot.manaCost(), "Native addon actual debit matches quote once " + spell.getSpellId());
            spell.onServerCastComplete(world, 1, player, magic, false);
            NativeTuningCasts.finish(player, snapshot);
            magic.resetCastingState();
        }

        Entity spawned(String suffix) {
            List<Entity> matching = entities.stream().filter(entity -> entity.getClass().getName().endsWith(suffix)).toList();
            require(matching.size() == 1, "Exactly one actual native effect " + suffix);
            return matching.getFirst();
        }

        void editDefaults() {
            var tuning = book.get(ArcanumTuningComponents.SPELL_TUNING.get());
            book.set(ArcanumTuningComponents.SPELL_TUNING.get(), tuning.withSpell(spell.getSpellResource(), SpellParameters.EMPTY));
        }

        @Override public void close() {
            NeoForge.EVENT_BUS.unregister(join);
            entities.forEach(Entity::discard);
            if (snapshot != null) NativeTuningCasts.finish(player, snapshot);
            TuningService.clearPlayer(player.getUUID());
            magic.resetCastingState();
        }
    }

    private static double getter(Object target, String name, LivingEntity caster) {
        Method method = caster == null ? method(target.getClass(), name, int.class)
                : method(target.getClass(), name, int.class, LivingEntity.class);
        Object value = caster == null ? call(method, target, 1) : call(method, target, 1, caster);
        return ((Number) value).doubleValue();
    }

    private static double number(Object target, String name) { return ((Number) invoke(target, name)).doubleValue(); }
    private static Object invoke(Object target, String name) { return call(method(target.getClass(), name), target); }
    private static Class<?> type(String name) {
        try { return Class.forName(name); }
        catch (ReflectiveOperationException failure) { throw new AssertionError("Addon runtime class missing " + name, failure); }
    }
    private static Method method(Class<?> target, String name, Class<?>... params) {
        try { Method method = target.getDeclaredMethod(name, params); method.setAccessible(true); return method; }
        catch (ReflectiveOperationException failure) { throw new AssertionError("Native method missing " + target.getName() + "." + name, failure); }
    }
    private static Object call(Method method, Object target, Object... args) {
        try { return method.invoke(target, args); }
        catch (ReflectiveOperationException failure) { throw new AssertionError("Native method failed " + method, failure); }
    }
    private static Object field(Object target, String name) {
        try { Field field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target); }
        catch (ReflectiveOperationException failure) { throw new AssertionError("Native effect field missing " + name, failure); }
    }
    private static void close(double actual, double expected, String message) {
        require(Math.abs(actual - expected) < Math.max(.0001, Math.abs(expected) * .0001), message + " actual=" + actual + " expected=" + expected);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        assertions++;
    }
    private NativeAddonRuntimeAcceptance() {}
}
