package dev.arcanum.irons.manacolor.visual;

import com.mojang.logging.LogUtils;
import dev.arcanum.irons.manacolor.ManaCastColor;
import dev.arcanum.irons.manacolor.spell.SpellManaColorContext;
import io.netty.buffer.Unpooled;
import io.redspace.ironsspellbooks.network.particles.AbsorptionParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.BloodSiphonParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.FortifyAreaParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.FrostStepParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.HealParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.OakskinParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.RegenCloudParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.ShockwaveParticlesPacket;
import io.redspace.ironsspellbooks.network.particles.TeleportParticlesPacket;
import io.redspace.ironsspellbooks.registries.ParticleRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Uses the registered gameplay codecs in an isolated server; this does not assert rendered gameplay coverage. */
@EventBusSubscriber(modid = "arcanum")
public final class SpellManaVisualRuntimeProbe {
    @SubscribeEvent public static void started(ServerStartedEvent event) {
        if (!Boolean.getBoolean("arcanum.spellVisualProbe")) return;
        try { run(event.getServer().overworld()); }
        catch (Throwable failure) { LogUtils.getLogger().error("ARCANUM_NATIVE_VISUAL_PROBE FAIL", failure); }
    }

    public static void run(ServerLevel world) {
        ManaCastColor blue = new ManaCastColor(UUID.randomUUID(), 0x75B9FF);
        ManaCastColor green = new ManaCastColor(UUID.randomUUID(), 0x80E8A0);
        ResourceLocation dimension = world.dimension().location();
        Vec3 start = new Vec3(1.25, 24, -3.5), end = new Vec3(18, 40, 7.5);
        List<CustomPacketPayload> fixtures = List.of(
                new TeleportParticlesPacket(start, end), new HealParticlesPacket(start),
                new ShockwaveParticlesPacket(start, 3.5f, ParticleRegistry.FIRE_PARTICLE.get()),
                new FrostStepParticlesPacket(start, end), new AbsorptionParticlesPacket(start),
                new FortifyAreaParticlesPacket(start), new RegenCloudParticlesPacket(start),
                new OakskinParticlesPacket(start), new BloodSiphonParticlesPacket(start, end));
        SpellManaVisualPayload sample = null;
        for (CustomPacketPayload fixture : fixtures) {
            ClientboundCustomPayloadPacket original = new ClientboundCustomPayloadPacket(fixture);
            var result = SpellManaVisuals.wrap(original, dimension, blue, world.registryAccess());
            require(result instanceof ClientboundCustomPayloadPacket wrapped
                    && wrapped.payload() instanceof SpellManaVisualPayload, "native registered packet wraps");
            var envelope = (SpellManaVisualPayload) ((ClientboundCustomPayloadPacket) result).payload();
            RegistryFriendlyByteBuf wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
            try {
                SpellManaVisualPayload.STREAM_CODEC.encode(wire, envelope);
                SpellManaVisualPayload received = SpellManaVisualPayload.STREAM_CODEC.decode(wire);
                require(received.dimension().equals(dimension) && received.color().equals(blue), "wire preserves dimension/caster/RGB");
                var restored = received.decodeOriginal(world.registryAccess());
                require(restored.payload().getClass() == fixture.getClass(), "native class reconstructed by registered codec");
                var reencoded = (SpellManaVisualPayload) ((ClientboundCustomPayloadPacket)
                        SpellManaVisuals.wrap(restored, dimension, blue, world.registryAccess())).payload();
                require(Arrays.equals(envelope.body(), reencoded.body()), "all native geometry/count/options bytes preserved exactly");
                require(SpellManaVisuals.wrap(result, dimension, green, world.registryAccess()) == result, "wrapper cannot recursively nest");
                require(SpellManaVisuals.wrap(original, dimension, null, world.registryAccess()) == original, "absent RGB leaves original packet intact");
                sample = received;
            } finally { wire.release(); }
        }
        var brand = new ClientboundCustomPayloadPacket(new BrandPayload("visual-probe"));
        require(SpellManaVisuals.wrap(brand, dimension, blue, world.registryAccess()) == brand, "vanilla payload unaffected");
        final SpellManaVisualPayload envelope = sample;
        int[] calls = {0};
        SpellManaVisuals.dispatch(envelope, dimension, () -> {
            require(SpellManaColorContext.current().orElseThrow().equals(blue), "native callback executes under exact snapshot");
            calls[0]++;
        });
        require(calls[0] == 1 && SpellManaColorContext.current().isEmpty(), "native callback runs once and scope releases");
        try (var outer = SpellManaColorContext.push(green)) {
            SpellManaVisuals.dispatch(envelope, dimension, () -> require(SpellManaColorContext.current().orElseThrow().equals(blue), "nested caster isolated"));
            require(SpellManaColorContext.current().orElseThrow().equals(green), "outer caster restored");
        }
        SpellManaVisuals.dispatch(envelope, ResourceLocation.withDefaultNamespace("the_nether"), () -> {
            require(SpellManaColorContext.current().isEmpty(), "dimension transition disables visual tint"); calls[0]++;
        });
        require(calls[0] == 2, "dimension transition preserves original state handling once");
        try {
            SpellManaVisuals.dispatch(envelope, dimension, () -> { throw new IllegalStateException("fixture"); });
            throw new IllegalStateException("callback exception was swallowed");
        } catch (IllegalStateException expected) { require(SpellManaColorContext.current().isEmpty(), "scope releases on native handler exception"); }
        byte[] copy = envelope.body();
        byte first = copy[0]; copy[0] ^= 0x7F;
        require(envelope.body()[0] == first, "packet bytes cannot be mutated through accessor");
        rejected(() -> new SpellManaVisualPayload(dimension, blue, new byte[SpellManaVisualPayload.MAX_BODY_BYTES + 1]), "oversized body");
        RegistryFriendlyByteBuf invalid = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
        try {
            invalid.writeResourceLocation(dimension); invalid.writeUUID(blue.casterId()); invalid.writeInt(blue.rgb());
            invalid.writeVarInt(SpellManaVisualPayload.MAX_BODY_BYTES + 1);
            rejected(() -> SpellManaVisualPayload.STREAM_CODEC.decode(invalid), "oversized wire length rejected before allocation");
        } finally { invalid.release(); }
        RegistryFriendlyByteBuf recursive = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
        try {
            recursive.writeResourceLocation(SpellManaVisualPayload.TYPE.id());
            byte[] bytes = new byte[recursive.readableBytes()]; recursive.readBytes(bytes);
            rejected(() -> new SpellManaVisualPayload(dimension, blue, bytes), "recursive Arcanum payload rejected");
        } finally { recursive.release(); }
        RegistryFriendlyByteBuf optional = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
        try {
            optional.writeResourceLocation(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "missing_visual_probe"));
            optional.writeInt(17);
            byte[] bytes = new byte[optional.readableBytes()]; optional.readBytes(bytes);
            require(new SpellManaVisualPayload(dimension, blue, bytes).decodeOriginal(world.registryAccess()).payload()
                    instanceof net.minecraft.network.protocol.common.custom.DiscardedPayload,
                    "missing optional native codec preserves the normal platform discard behavior");
        } finally { optional.release(); }
        LogUtils.getLogger().info("ARCANUM_NATIVE_VISUAL_PROBE PASS nativeCodecs=9 exactBytes=true singleDispatch=true scope=true dimensions=true maxBytes=true recursion=false visual=false");
    }
    private static void rejected(Runnable operation, String message) {
        boolean rejected = false;
        try { operation.run(); } catch (RuntimeException expected) { rejected = true; }
        require(rejected, message);
    }
    private static void require(boolean condition, String message) { if (!condition) throw new IllegalStateException("Native visual probe: " + message); }
    private SpellManaVisualRuntimeProbe() { }
}
