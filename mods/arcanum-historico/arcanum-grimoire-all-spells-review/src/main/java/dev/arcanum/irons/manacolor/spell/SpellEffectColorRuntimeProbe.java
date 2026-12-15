package dev.arcanum.irons.manacolor.spell;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.ManaCastColorCarrier;
import dev.arcanum.irons.manacolor.ManaColorProfileStore;
import io.redspace.ironsspellbooks.capabilities.magic.PortalManager;
import io.redspace.ironsspellbooks.entity.spells.fireball.MagicFireball;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalData;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalEntity;
import io.redspace.ironsspellbooks.registries.EntityRegistry;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Opt-in isolated-server checks of scope, attribution, save/load, transport and exclusions. */
public final class SpellEffectColorRuntimeProbe {
    public static void run(ServerLevel world) {
        List<Entity> cleanup = new ArrayList<>();
        FakePlayer caster = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "ArcanumColorProbe"));
        var position = world.getSharedSpawnPos().above(30);
        world.getChunkAt(position);
        caster.setPos(position.getX(), position.getY(), position.getZ());
        ManaCastColor blue = new ManaCastColor(caster.getUUID(), 0x75B9FF);
        ManaColorProfileStore profiles = ManaColorProfileStore.get(world.getServer());
        profiles.setColor(caster.getUUID(), blue.rgb());
        try {
            PortalData pair = new PortalData();
            pair.setPortalDuration(200);
            PortalEntity parent = new PortalEntity(world, pair);
            parent.setPos(caster.position());
            cleanup.add(parent);
            try (var ignored = SpellManaColorContext.push(blue)) { require(world.addFreshEntity(parent), "effect spawns"); }
            require(SpellManaColorContext.current().isEmpty(), "cast scope releases on return");
            require(SpellEffectColors.colorFor(parent).orElseThrow().equals(blue), "spawn owns caster snapshot");

            profiles.setColor(caster.getUUID(), 0xFF7777);
            require(SpellEffectColors.colorFor(parent).orElseThrow().equals(blue), "profile edits do not repaint existing effect");
            PortalEntity[] child = {null};
            PortalData emitterPair = new PortalData();
            emitterPair.setPortalDuration(200);
            PortalEntity emitter = new PortalEntity(world, emitterPair) {
                @Override public void tick() {
                    require(SpellManaColorContext.current().orElseThrow().equals(blue), "server tick restores frozen parent scope");
                    PortalData childPair = new PortalData();
                    childPair.setPortalDuration(200);
                    child[0] = new PortalEntity(world, childPair);
                    child[0].setPos(position());
                    require(world.addFreshEntity(child[0]), "delayed child spawns");
                }
            };
            emitter.setPos(caster.position());
            cleanup.add(emitter);
            try (var ignored = SpellManaColorContext.push(blue)) { require(world.addFreshEntity(emitter), "emitter spawns"); }
            world.tickNonPassenger(emitter);
            cleanup.add(child[0]);
            require(SpellEffectColors.colorFor(child[0]).orElseThrow().equals(blue), "delayed child inherits old snapshot");
            require(SpellManaColorContext.current().isEmpty(), "tick scope releases");

            CompoundTag nbt = new CompoundTag();
            parent.saveWithoutId(nbt);
            PortalEntity restored = new PortalEntity(EntityRegistry.PORTAL.get(), world);
            restored.load(nbt);
            require(SpellEffectColors.colorFor(restored).orElseThrow().equals(blue), "NBT restores source and RGB");
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            SpellEffectColorPayload payload = SpellEffectColorPayload.of(parent, blue);
            SpellEffectColorPayload.STREAM_CODEC.encode(buffer, payload);
            require(SpellEffectColorPayload.STREAM_CODEC.decode(buffer).equals(payload), "network metadata round trip is exact");
            buffer.release();
            require(!new SpellEffectColorPayload(world.dimension().location(), parent.getId(), UUID.randomUUID(), blue).apply(world),
                    "stale entity ID cannot color another UUID");
            require(payload.apply(world), "matching tracked effect accepts server payload");

            Arrow normalArrow = new Arrow(EntityType.ARROW, world);
            normalArrow.setOwner(caster);
            normalArrow.setPos(caster.position());
            cleanup.add(normalArrow);
            require(world.addFreshEntity(normalArrow) && SpellEffectColors.colorFor(normalArrow).isEmpty(),
                    "ordinary bow projectile outside spell scope stays original");
            Arrow magicArrow = new Arrow(EntityType.ARROW, world);
            magicArrow.setOwner(caster);
            magicArrow.setPos(caster.position());
            cleanup.add(magicArrow);
            try (var ignored = SpellManaColorContext.push(blue)) { require(world.addFreshEntity(magicArrow), "spell-created vanilla arrow spawns"); }
            require(SpellEffectColors.colorFor(magicArrow).orElseThrow().equals(blue), "vanilla arrow receives only proven cast snapshot");
            CompoundTag arrowNbt = new CompoundTag();
            magicArrow.saveWithoutId(arrowNbt);
            Arrow restoredArrow = new Arrow(EntityType.ARROW, world);
            restoredArrow.load(arrowNbt);
            require(SpellEffectColors.colorFor(restoredArrow).orElseThrow().equals(blue), "vanilla spell marker survives NBT");
            require(SpellEffectColorPayload.of(magicArrow, blue).apply(world), "marked vanilla spell arrow receives synchronization");
            ManaCastColor wrongCaster = new ManaCastColor(UUID.randomUUID(), blue.rgb());
            require(!SpellEffectColorPayload.of(magicArrow, wrongCaster).apply(world), "known vanilla owner mismatch rejects metadata");

            Pig mob = new Pig(EntityType.PIG, world);
            ItemEntity item = new ItemEntity(world, caster.getX(), caster.getY(), caster.getZ(), new ItemStack(Items.DIAMOND));
            ((SpellEffectColorCarrier) mob).arcanum$setSpellEffectColor(blue);
            ((SpellEffectColorCarrier) item).arcanum$setSpellEffectColor(blue);
            require(SpellEffectColors.colorFor(mob).isEmpty() && SpellEffectColors.colorFor(item).isEmpty(), "mob bodies and common items excluded");
            MagicFireball fireball = new MagicFireball(world, caster);
            ManaCastColor original = ((ManaCastColorCarrier) fireball).arcanum$getManaCastColor().orElseThrow();
            ((SpellEffectColorCarrier) fireball).arcanum$setSpellEffectColor(blue);
            require(SpellEffectColors.colorFor(fireball).orElseThrow().equals(original), "approved Fireball carrier remains authoritative");

            UUID firstHash = new UUID(0, 0), collisionHash = new UUID(1L << 32, 1);
            require(firstHash.hashCode() == collisionHash.hashCode(), "hash collision fixture");
            SpellCastColors.acceptClientProfile(new ManaCastColor(firstHash, 0x75B9FF));
            require(SpellEffectColors.colorForCasterHash(firstHash.hashCode()).isPresent(), "unique addon caster hash resolves synchronized RGB");
            SpellCastColors.acceptClientProfile(new ManaCastColor(collisionHash, 0x80E8A0));
            require(SpellEffectColors.colorForCasterHash(firstHash.hashCode()).isEmpty(), "ambiguous addon caster hash fails closed");
            dev.arcanum.irons.manacolor.spell.buff.SpellBuffColorRuntimeProbe.run(world);
            LogUtils.getLogger().info("ARCANUM_SPELL_EFFECT_COLOR_PROBE PASS attribution=true delayedChildren=true persistence=true transport=true exclusions=true vanillaSpellArrow=true ordinaryArrowUnchanged=true fireballPriority=true hashCollision=true visual=false");
        } finally {
            cleanup.forEach(entity -> { if (entity instanceof PortalEntity) PortalManager.INSTANCE.removePortalData(entity.getUUID()); entity.discard(); });
            profiles.clearColor(caster.getUUID());
            SpellCastColors.clearAll();
        }
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException("Spell effect color probe: " + message); }
    private SpellEffectColorRuntimeProbe() { }
}
