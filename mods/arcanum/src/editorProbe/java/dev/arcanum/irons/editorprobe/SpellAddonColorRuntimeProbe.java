package dev.arcanum.irons.editorprobe;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.client.color.spell.SpellManaRenderEligibility;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.spell.SpellEffectColorCarrier;
import dev.arcanum.irons.manacolor.spell.SpellEffectColors;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import dev.arcanum.irons.manacolor.visual.SpellManaVisuals;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Development-only checks against the actual loaded spell/entity registries; never in the release JAR. */
@EventBusSubscriber(modid = "arcanum")
public final class SpellAddonColorRuntimeProbe {
    private static final Set<String> BASE = Set.of("irons_spellbooks", "ironsable", "wind_spellbooks", "arcanum");

    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.spellAddonColorProbe")) return;
        try {
            var world = event.getServer().overworld();
            var namespaces = new TreeSet<String>();
            int spells = 0;
            for (ResourceLocation id : SpellRegistry.REGISTRY.keySet()) {
                require(SpellEffectColors.supports(id), "Registered spell excluded: " + id);
                namespaces.add(id.getNamespace());
                if (!"arcanum".equals(id.getNamespace()))
                    require(SpellManaVisuals.supports(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "probe_visual")),
                            "Registered addon visual channel excluded: " + id);
                spells++;
            }
            require(spells > 0, "Spell registry is not loaded");
            for (String namespace : Set.of("irons_spellbooks", "ironsable", "wind_spellbooks")) {
                ResourceLocation baseId = ResourceLocation.fromNamespaceAndPath(namespace, "probe_visual");
                require(SpellEffectColors.supports(baseId) && SpellManaVisuals.supports(baseId),
                        "Established namespace lost compatibility: " + namespace);
            }
            require(!SpellEffectColors.supports(ResourceLocation.fromNamespaceAndPath("arcanum_unregistered_probe", "spell")),
                    "Unregistered addon was accepted");
            require(!SpellManaVisuals.supports(ResourceLocation.fromNamespaceAndPath("arcanum", "mana_native_visual")),
                    "Own visual envelope can recurse");
            require(!SpellManaVisuals.supports(ResourceLocation.withDefaultNamespace("brand")), "Vanilla state channel accepted");
            require(!SpellEffectColors.supports(null) && !SpellManaVisuals.supports(null), "Null ID accepted");

            var caster = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "AddonColorProbe"));
            ManaCastColor color = new ManaCastColor(caster.getUUID(), 0x263746);
            var unsupportedVisual = new CustomPacketPayload() {
                @Override public Type<? extends CustomPacketPayload> type() {
                    return new Type<CustomPacketPayload>(ResourceLocation.fromNamespaceAndPath(
                            "irons_spellbooks", "arcanum_probe_missing_codec"));
                }
            };
            var originalPacket = new ClientboundCustomPayloadPacket(unsupportedVisual);
            require(SpellManaVisuals.wrap(originalPacket, world.dimension().location(), color, world.registryAccess()) == originalPacket,
                    "Unsupported codec did not preserve the exact original packet");
            var arrow = new Arrow(EntityType.ARROW, world);
            arrow.setOwner(caster);
            require(!SpellEffectColors.attachOnSpawn(arrow), "Ordinary owned arrow received mana outside a cast");
            try (var ignored = SpellManaColorContext.push(new ManaCastColor(UUID.randomUUID(), color.rgb()))) {
                require(!SpellEffectColors.attachOnSpawn(arrow), "A different caster colored an owned projectile");
            }
            try (var ignored = SpellManaColorContext.push(color)) {
                require(SpellEffectColors.attachOnSpawn(arrow), "Spell arrow did not receive its owner's snapshot");
            }
            require(SpellEffectColors.colorFor(arrow).orElseThrow().equals(color), "Spell ownership changed");
            require(SpellManaRenderEligibility.accepts(arrow), "Proven spell arrow geometry excluded");

            var mob = new Pig(EntityType.PIG, world);
            var item = new ItemEntity(world, 0, 100, 0, new ItemStack(Items.DIAMOND));
            try (var ignored = SpellManaColorContext.push(color)) {
                require(!SpellEffectColors.attachOnSpawn(mob) && !SpellEffectColors.attachOnSpawn(item),
                        "Ordinary mob or item inherited cast color");
            }
            require(!SpellManaRenderEligibility.accepts(mob) && !SpellManaRenderEligibility.accepts(item),
                    "Ordinary mob or item geometry accepted");

            // Sample one actual nonliving effect per new addon, without inserting it into the world.
            var checked = new HashSet<String>();
            for (ResourceLocation id : BuiltInRegistries.ENTITY_TYPE.keySet().stream().sorted().toList()) {
                String namespace = id.getNamespace();
                if (BASE.contains(namespace) || !namespaces.contains(namespace) || checked.contains(namespace)) continue;
                EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
                if (type == null || type.getCategory() != MobCategory.MISC) continue;
                Entity effect = type.create(world);
                if (effect == null || effect instanceof LivingEntity || effect instanceof ItemEntity
                        || effect instanceof ManaCastColorCarrier || !(effect instanceof SpellEffectColorCarrier carrier)) continue;
                if (!SpellEffectColors.mayCarrySnapshot(effect)) continue;
                if (effect instanceof Projectile projectile) projectile.setOwner(caster);
                require(!SpellEffectColors.attachOnSpawn(effect), "Addon namespace alone supplied ownership: " + id);
                require(SpellEffectColors.colorFor(effect).isEmpty(), "Unproven addon effect already colored: " + id);
                try (var ignored = SpellManaColorContext.push(color)) {
                    require(SpellEffectColors.attachOnSpawn(effect), "Captured addon effect did not inherit color: " + id);
                }
                require(SpellEffectColors.colorFor(effect).orElseThrow().equals(color), "Addon snapshot mismatch: " + id);
                CompoundTag saved = new CompoundTag();
                SpellEffectColors.save(effect, saved);
                carrier.arcanum$setSpellEffectColor(null);
                SpellEffectColors.load(effect, saved);
                require(SpellEffectColors.colorFor(effect).orElseThrow().equals(color), "Addon snapshot did not reload: " + id);
                checked.add(namespace);
            }
            require(SpellManaColorContext.current().isEmpty(), "Cast scope leaked");
            LogUtils.getLogger().info("ARCANUM_SPELL_ADDON_COLOR PASS registeredSpells={} namespaces={} sampledAddonEffects={} ownerProof=true ordinaryMobItemExcluded=true recursiveEnvelopeExcluded=true",
                    spells, namespaces, checked.size());
        } catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_SPELL_ADDON_COLOR FAIL", failure); }
        finally { event.getServer().execute(() -> event.getServer().halt(false)); }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    /** Warm the namespace lookup during registration, before ServerStarted verifies the final registry. */
    @EventBusSubscriber(modid = "arcanum", bus = EventBusSubscriber.Bus.MOD)
    public static final class PendingRegistration {
        @SubscribeEvent public static void registered(RegisterEvent event) {
            if (!Boolean.getBoolean("arcanum.spellAddonColorProbe")
                    || !event.getRegistryKey().equals(SpellRegistry.SPELL_REGISTRY_KEY)) return;
            require(!SpellEffectColors.supports(ResourceLocation.fromNamespaceAndPath("arcanum_unregistered_probe", "pending")),
                    "Unregistered namespace accepted during spell registration");
        }
        private PendingRegistration() { }
    }
    private SpellAddonColorRuntimeProbe() { }
}
