package dev.arcanum.irons.spells.crush;

import com.mojang.serialization.Codec;
import io.redspace.ironsspellbooks.api.config.RegisterConfigParametersEvent;
import io.redspace.ironsspellbooks.api.config.SpellConfigManager;
import io.redspace.ironsspellbooks.api.config.SpellConfigParameter;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/** Per-spell parameters use Iron's existing config/override/synchronization system. */
@EventBusSubscriber(modid = "arcanum")
public final class CrushSpellConfig {
    public static final SpellConfigParameter<Integer> PREPARATION_TICKS = integer("crush_preparation_ticks", 12);
    public static final SpellConfigParameter<Integer> FALL_TICKS = integer("crush_fall_ticks", 8);
    public static final SpellConfigParameter<Integer> RESULT_TICKS = integer("crush_result_ticks", 6);
    public static final SpellConfigParameter<Double> MARK_RADIUS = decimal("crush_mark_radius", .25, 4, .85);
    public static final SpellConfigParameter<Double> MAXIMUM_RADIUS = decimal("crush_maximum_radius", .5, 12, 5);
    public static final SpellConfigParameter<Double> ACQUISITION_RANGE = decimal("crush_acquisition_range", 0, Float.MAX_VALUE, 16);
    public static final SpellConfigParameter<Double> BASE_DAMAGE = decimal("crush_base_damage", 0, Integer.MAX_VALUE, 3);
    public static final SpellConfigParameter<Integer> BASE_MANA = new SpellConfigParameter<>(id("crush_base_mana"), Codec.intRange(0, Integer.MAX_VALUE), 40);

    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("arcanum", name); }
    private static SpellConfigParameter<Integer> integer(String name, int value) {
        return new SpellConfigParameter<>(id(name), Codec.intRange(1, Integer.MAX_VALUE), value);
    }
    private static SpellConfigParameter<Double> decimal(String name, double min, double max, double value) {
        return new SpellConfigParameter<>(id(name), Codec.doubleRange(min, max), value);
    }

    @SubscribeEvent public static void registerParameters(RegisterConfigParametersEvent event) {
        event.register(PREPARATION_TICKS); event.register(FALL_TICKS); event.register(RESULT_TICKS);
        event.register(MARK_RADIUS); event.register(MAXIMUM_RADIUS); event.register(ACQUISITION_RANGE);
        event.register(BASE_DAMAGE); event.register(BASE_MANA);
    }
    public static <T> T value(AbstractSpell spell, SpellConfigParameter<T> parameter) {
        return SpellConfigManager.getSpellConfigValue(spell, parameter);
    }
    private CrushSpellConfig() { }
}
