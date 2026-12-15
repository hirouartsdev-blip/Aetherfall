package dev.arcanum.irons.robes.item;

import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Arcano schools retain their own identities while using attributes consumed by the installed spell mods. */
public enum MageRobeSchool {
    ARCANE("arcane", "Arcane", 0x7047AE),
    EARTH("earth", "Earth", 0x916548),
    FIRE("fire", "Fire", 0x81384B),
    GRAVITY("gravity", "Gravity", 0x503879),
    HOLY("holy", "Holy", 0xECE6CD),
    ICE("ice", "Ice", 0x8AD7E3),
    LIGHTNING("lightning", "Lightning", 0x243C69),
    NATURE("nature", "Nature", 0x71A349),
    NECROMANCY("necromancy", "Necromancy", 0x29262D),
    SUMMONING("summoning", "Summoning", 0x3A8A80),
    TIME("time", "Temporal", 0xCC9158),
    VOID("void", "Void", 0x201A2B),
    WATER("water", "Water", 0x326ABA),
    WIND("wind", "Wind", 0xC9D6DB);

    private final String path;
    private final String displayName;
    private final int defaultTint;

    MageRobeSchool(String path, String displayName, int defaultTint) {
        this.path = path;
        this.displayName = displayName;
        this.defaultTint = defaultTint;
    }

    public String path() { return path; }
    public String displayName() { return displayName; }
    public int defaultTint() { return defaultTint; }

    public int detailTint() {
        return switch (this) {
            case ARCANE -> 0xD3AE67;
            case EARTH -> 0x738D54;
            case FIRE -> 0xF2B255;
            case GRAVITY -> 0xC7ADD9;
            case HOLY -> 0xF2CD66;
            case ICE -> 0xE5F8FF;
            case LIGHTNING -> 0xE8BC49;
            case NATURE -> 0xD7D2AA;
            case NECROMANCY -> 0xD8CEB5;
            case SUMMONING -> 0xEDD2A7;
            case TIME -> 0xEAD293;
            case VOID -> 0xA677B4;
            case WATER -> 0x82C8E5;
            case WIND -> 0x809FAF;
        };
    }

    public String tooltipKey() { return "tooltip.arcanum.elemental_robe." + path; }

    /** Earth and gravity map to the actual Iron schools of Earthquake/Stomp and Gravity Fissure/Black Hole. */
    public Holder<Attribute> bonusAttribute() {
        return switch (this) {
            case ARCANE -> AttributeRegistry.SPELL_POWER;
            case EARTH, NATURE -> AttributeRegistry.NATURE_SPELL_POWER;
            case FIRE -> AttributeRegistry.FIRE_SPELL_POWER;
            case GRAVITY -> AttributeRegistry.ENDER_SPELL_POWER;
            case HOLY -> AttributeRegistry.HOLY_SPELL_POWER;
            case ICE -> AttributeRegistry.ICE_SPELL_POWER;
            case LIGHTNING -> AttributeRegistry.LIGHTNING_SPELL_POWER;
            case NECROMANCY -> AttributeRegistry.BLOOD_SPELL_POWER;
            case SUMMONING -> AttributeRegistry.EVOCATION_SPELL_POWER;
            case TIME -> AttributeRegistry.COOLDOWN_REDUCTION;
            case VOID -> AttributeRegistry.ELDRITCH_SPELL_POWER;
            case WATER -> AttributeRegistry.MANA_REGEN;
            case WIND -> windPower().orElse(AttributeRegistry.EVOCATION_SPELL_POWER);
        };
    }

    public double bonusAmount() { return this == ARCANE || this == TIME ? 0.02 : 0.03; }

    public static boolean hasWindSchool() { return windPower().isPresent(); }

    private static java.util.Optional<Holder<Attribute>> windPower() {
        return BuiltInRegistries.ATTRIBUTE.getHolder(ResourceKey.create(Registries.ATTRIBUTE,
                ResourceLocation.fromNamespaceAndPath("wind_spellbooks", "wind_spell_power")))
                .map(holder -> holder);
    }

    /** Every catalyst is an ordinary non-dye item, so attunement never competes with layer dyeing. */
    public Item catalyst() {
        return switch (this) {
            case ARCANE -> Items.AMETHYST_SHARD;
            case EARTH -> Items.CLAY_BALL;
            case FIRE -> Items.BLAZE_POWDER;
            case GRAVITY -> Items.OBSIDIAN;
            case HOLY -> Items.GLOWSTONE_DUST;
            case ICE -> Items.PACKED_ICE;
            case LIGHTNING -> Items.COPPER_INGOT;
            case NATURE -> Items.OAK_LEAVES;
            case NECROMANCY -> Items.BONE;
            case SUMMONING -> Items.ENDER_PEARL;
            case TIME -> Items.CLOCK;
            case VOID -> Items.ECHO_SHARD;
            case WATER -> Items.PRISMARINE_SHARD;
            case WIND -> Items.FEATHER;
        };
    }
}
