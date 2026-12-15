package dev.arcanum.irons.manacolor.spell;

import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.entity.mobs.IMagicSummon;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.neoforged.neoforge.entity.PartEntity;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Server-authored colors of magic effect entities only, independent of the observing player. */
public final class SpellEffectColors {
    public static final String NBT_KEY = "arcanum:spell_effect_color";
    private static final Set<String> BASE_NAMESPACES = Set.of("irons_spellbooks", "ironsable", "wind_spellbooks", "arcanum");
    private record NamespaceCache(int spellCount, Set<String> namespaces) { }
    private static volatile NamespaceCache namespaceCache = new NamespaceCache(-1, Set.of());
    /** A pre-registration lookup is refreshed when the live registry gains addon spells. */
    public static boolean supports(ResourceLocation id) {
        if (id == null) return false;
        String namespace = id.getNamespace();
        if (BASE_NAMESPACES.contains(namespace)) return true;
        int count = SpellRegistry.REGISTRY.size();
        NamespaceCache current = namespaceCache;
        if (current.spellCount() != count) {
            synchronized (SpellEffectColors.class) {
                current = namespaceCache;
                if (current.spellCount() != count) {
                    current = new NamespaceCache(count, SpellRegistry.REGISTRY.keySet().stream()
                            .map(ResourceLocation::getNamespace).collect(Collectors.toUnmodifiableSet()));
                    namespaceCache = current;
                }
            }
        }
        return current.namespaces().contains(namespace);
    }
    private static final ResourceLocation BLOOD_SCHOOL = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "blood");
    /** Blood magic is the caster's blood, not mana: it always keeps its native palette. */
    public static boolean isBloodSpell(ResourceLocation spellId) {
        if (spellId == null) return false;
        try {
            AbstractSpell spell = SpellRegistry.getSpell(spellId);
            return spell != null && spell.getSchoolType() != null && BLOOD_SCHOOL.equals(spell.getSchoolType().getId());
        } catch (RuntimeException unresolvedSchool) { return false; }
    }
    /** Mana-colored spells: every registered spell namespace except the blood school. */
    public static boolean supportsSpell(ResourceLocation spellId) { return supports(spellId) && !isBloodSpell(spellId); }
    /**
     * Magic constructs that Iron's implements as living bodies (Wisp, Spectral Hammer, Firefly Swarm,
     * Void Tentacles, Roots). They are spell geometry, not creatures, so they carry the cast color too.
     */
    public static boolean livingSpellEffect(Entity entity) {
        if (!(entity instanceof LivingEntity) || entity instanceof IMagicSummon || entity instanceof net.minecraft.world.entity.player.Player) return false;
        String name = entity.getClass().getName();
        if (!name.contains(".entity.spells.") || name.contains(".summoned_weapons.") || name.contains(".scapegoat.")) return false;
        return supports(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
    }
    public static boolean mayCarrySnapshot(Entity entity) {
        if (entity == null || entity instanceof ItemEntity || entity instanceof ExperienceOrb) return false;
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (entity instanceof LivingEntity) return (entity instanceof IMagicSummon || livingSpellEffect(entity)) && supports(id);
        return supports(id) || (id != null && "minecraft".equals(id.getNamespace())
                && (entity instanceof Projectile || entity instanceof LightningBolt || entity instanceof EvokerFangs));
    }
    // Preserve the established native fallback without granting an addon namespace ownership proof.
    // New addon geometry must already carry a snapshot or be created inside a captured spell scope.
    private static boolean nativeSpellNamespace(Entity entity) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return id != null && BASE_NAMESPACES.contains(id.getNamespace());
    }
    public static boolean eligible(Entity entity) {
        return (!(entity instanceof LivingEntity) || livingSpellEffect(entity)) && mayCarrySnapshot(entity) && (nativeSpellNamespace(entity)
                || entity instanceof SpellEffectColorCarrier carrier && carrier.arcanum$getSpellEffectColor().isPresent());
    }
    public static boolean matchesVanillaOwner(Entity entity, ManaCastColor snapshot) {
        if (nativeSpellNamespace(entity)) return true;
        Entity owner = entity instanceof Projectile projectile ? projectile.getOwner()
                : entity instanceof LightningBolt bolt ? bolt.getCause()
                : entity instanceof EvokerFangs fangs ? fangs.getOwner() : null;
        return owner == null || owner.getUUID().equals(snapshot.casterId())
                || colorFor(owner).map(color -> color.casterId().equals(snapshot.casterId())).orElse(false);
    }

    public static Optional<ManaCastColor> colorFor(Entity entity) {
        if (entity == null) return Optional.empty();
        if (entity instanceof LivingEntity && !livingSpellEffect(entity)) return Optional.empty();
        // Existing Fireball ownership remains authoritative, including an intentionally absent color.
        if (entity instanceof ManaCastColorCarrier original) return original.arcanum$getManaCastColor();
        if (entity instanceof PartEntity<?> part) return colorFor(part.getParent());
        return eligible(entity) && entity instanceof SpellEffectColorCarrier carrier
                ? carrier.arcanum$getSpellEffectColor() : Optional.empty();
    }
    /** Summons expose their snapshot only to visual particle ticking, never to a living-body renderer. */
    public static Optional<ManaCastColor> particleColorFor(Entity entity) {
        if (entity instanceof IMagicSummon && mayCarrySnapshot(entity) && entity instanceof SpellEffectColorCarrier carrier)
            return carrier.arcanum$getSpellEffectColor();
        if (entity instanceof PartEntity<?> part) return particleColorFor(part.getParent());
        return colorFor(entity);
    }
    public static Optional<ManaCastColor> colorForCaster(UUID caster) { return SpellCastColors.forClientCaster(caster); }
    public static Optional<ManaCastColor> colorForCasterHash(int casterHash) { return SpellCastColors.forClientCasterHash(casterHash); }

    public static Optional<ManaCastColor> capture(ServerPlayer caster) {
        return ManaColorProfileStore.get(caster.server).ensureColor(caster.getUUID())
                .stream().mapToObj(rgb -> new ManaCastColor(caster.getUUID(), rgb)).findFirst();
    }

    /** Called before tracking starts; child effects inherit the parent's frozen tick context. */
    public static boolean attachOnSpawn(Entity entity) {
        if (!mayCarrySnapshot(entity) || entity.level().isClientSide || entity instanceof ManaCastColorCarrier
                || !(entity instanceof SpellEffectColorCarrier carrier) || carrier.arcanum$getSpellEffectColor().isPresent()) return false;
        // Blood magic keeps its native colors: no owner/profile fallback inside its scope.
        if (SpellManaColorContext.suppressed()) return false;
        Optional<ManaCastColor> color = SpellManaColorContext.current();
        if (entity instanceof IMagicSummon) {
            color.ifPresent(snapshot -> SpellSummonColors.stage(entity, snapshot));
            return false; // Only SummonManager's SetSummonOwnerEvent can confirm this candidate.
        }
        // Vanilla projectiles and new addon effects require positive proof of a spell/effect callback.
        if (!nativeSpellNamespace(entity) && color.isEmpty()) return false;
        if (color.isEmpty() && entity instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            color = colorFor(owner);
            if (color.isEmpty() && owner instanceof ServerPlayer caster) color = capture(caster);
        }
        if (color.isEmpty() || !matchesVanillaOwner(entity, color.get())) return false;
        carrier.arcanum$setSpellEffectColor(color.get());
        return true;
    }

    public static void save(Entity entity, CompoundTag root) {
        if (!mayCarrySnapshot(entity) || entity instanceof ManaCastColorCarrier) return;
        particleColorFor(entity).ifPresent(color -> {
            CompoundTag snapshot = new CompoundTag();
            snapshot.putInt("schema", 1);
            snapshot.putUUID("caster", color.casterId());
            snapshot.putInt("rgb", color.rgb());
            root.put(NBT_KEY, snapshot);
        });
    }

    public static void load(Entity entity, CompoundTag root) {
        if (!mayCarrySnapshot(entity) || entity instanceof ManaCastColorCarrier || !(entity instanceof SpellEffectColorCarrier carrier)) return;
        carrier.arcanum$setSpellEffectColor(null);
        if (!root.contains(NBT_KEY, Tag.TAG_COMPOUND)) return;
        CompoundTag data = root.getCompound(NBT_KEY);
        if (data.getInt("schema") != 1 || !data.hasUUID("caster") || !data.contains("rgb", Tag.TAG_INT)) return;
        try {
            ManaCastColor color = new ManaCastColor(data.getUUID("caster"), data.getInt("rgb"));
            if (matchesVanillaOwner(entity, color)) carrier.arcanum$setSpellEffectColor(color);
        }
        catch (IllegalArgumentException malformedColor) { /* Invalid snapshots remain uncolored. */ }
    }
    private SpellEffectColors() { }
}
