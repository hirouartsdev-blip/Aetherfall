package dev.arcanum.irons.hurricane.client;

import dev.arcanum.irons.hurricane.HurricaneRegistry;
import dev.arcanum.irons.hurricane.field.HurricaneFieldEntity;
import dev.arcanum.irons.hurricane.network.HurricaneNetwork;
import io.redspace.ironsspellbooks.particle.SparkParticleOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Comparator;

/** Client-only registration and bounded supplemental fire sparks for the field renderer. */
public final class HurricaneVisualClient {
    private static final int MAX_NEAR_FIELDS = 8;
    private static final int SPARK_BUDGET_PER_TICK = 24;
    private static final SparkParticleOptions FIRE_SPARKS = new SparkParticleOptions(1.0F, 0.28F, 0.08F);

    public static void register(IEventBus modBus) {
        modBus.addListener(HurricaneVisualClient::registerRenderers);
        modBus.addListener(HurricaneVisualClient::registerReloadListeners);
        NeoForge.EVENT_BUS.addListener(HurricaneVisualClient::tick);
        HurricaneNetwork.CLIENT_CHARGE = HurricaneChargeVisuals::acceptCharge;
        HurricaneNetwork.CLIENT_TARGET = HurricaneChargeVisuals::acceptTarget;
        HurricaneChargeVisuals.register();
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(HurricaneRegistry.FIELD.get(), HurricaneFieldRenderer::new);
    }

    private static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener)
                HurricaneFieldRenderer::reloadTextures);
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return;
        var player = minecraft.player;
        var level = minecraft.level;
        var fields = level.getEntitiesOfClass(HurricaneFieldEntity.class,
                        player.getBoundingBox().inflate(96))
                .stream()
                .filter(HurricaneFieldEntity::isFireHurricane)
                .filter(field -> field.distanceToSqr(player) <= 96.0 * 96.0)
                .sorted(Comparator.comparingDouble(field -> field.distanceToSqr(player)))
                .limit(MAX_NEAR_FIELDS)
                .toList();

        int budget = SPARK_BUDGET_PER_TICK;
        double now = level.getGameTime();
        for (HurricaneFieldEntity field : fields) {
            float radius = field.getVisualRadius();
            float height = field.getVisualHeight();
            double power = field.getPower();
            if (!Float.isFinite(radius) || !Float.isFinite(height) || radius <= 0 || height <= 0
                    || !Double.isFinite(power) || !Double.isFinite(field.getX())
                    || !Double.isFinite(field.getY()) || !Double.isFinite(field.getZ())) continue;
            double spinScale = Math.sqrt(Math.clamp(power, 0.25, 8.0));
            for (int spark = 0; spark < 3 && budget > 0; spark++, budget--) {
                double fraction = (spark + level.random.nextDouble()) / 3.0;
                double angle = now * 0.13 * spinScale + spark * Math.PI * 2.0 / 3.0
                        + (level.random.nextDouble() - 0.5) * 0.3;
                double radial = radius * (0.38 + 0.54 * Math.pow(fraction, 0.65));
                double x = field.getX() + Math.cos(angle) * radial;
                double y = field.getY() + fraction * height;
                double z = field.getZ() + Math.sin(angle) * radial;
                Vec3 tangent = new Vec3(-Math.sin(angle), 0.06 + level.random.nextDouble() * 0.03,
                        Math.cos(angle)).scale(0.10);
                level.addParticle(FIRE_SPARKS, x, y, z, tangent.x, tangent.y, tangent.z);
            }
        }
    }

    private HurricaneVisualClient() { }
}
