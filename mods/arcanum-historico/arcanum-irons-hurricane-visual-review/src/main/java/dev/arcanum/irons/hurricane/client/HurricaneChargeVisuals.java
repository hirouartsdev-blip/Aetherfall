package dev.arcanum.irons.hurricane.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.arcanum.irons.hurricane.field.HurricaneFieldEntity;
import dev.arcanum.irons.hurricane.network.HurricaneChargeStatePayload;
import dev.arcanum.irons.hurricane.network.HurricaneTargetPayload;
import io.redspace.ironsspellbooks.particle.SparkParticleOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Client presentation for server-authorized hurricane charge and capture events. */
public final class HurricaneChargeVisuals {
    private static final ResourceLocation WIND_HURRICANE =
            ResourceLocation.fromNamespaceAndPath("arcanum", "hurricane");
    private static final ResourceLocation FIRE_HURRICANE =
            ResourceLocation.fromNamespaceAndPath("arcanum", "fire_hurricane");
    private static final ParticleOptions FIRE_SPARK = new SparkParticleOptions(1.0F, 0.28F, 0.08F);
    private static final int MAX_CHARGES = 32;
    private static final int MAX_FINISHED_CASTS = 512;
    private static final int MAX_TARGETS = 512;
    private static final int MAX_CHARGE_RENDERED = 8;
    private static final int MAX_TARGET_RENDERED = 48;
    private static final long CHARGE_KEEPALIVE_TICKS = 90;
    private static final long CANCEL_FADE_TICKS = 6;
    private static final long RELEASE_WAIT_TICKS = 6;
    private static final long TARGET_STATE_TTL = 1200;
    private static final long TARGET_BURST_TICKS = 8;
    private static final long FINISHED_CAST_TTL = 1200;

    private enum ChargePhase { PREPARING, READY, RELEASED, CANCELLED }

    private record Charge(UUID castId, UUID playerUUID, int playerId, ResourceLocation dimension,
                         ResourceLocation spellId, ChargePhase phase, long sequence,
                         int elapsedTicks, int requiredTicks, int fieldEntityId,
                         long receivedAt, long updatedAt) {
        boolean fire() { return FIRE_HURRICANE.equals(spellId); }
        float progress(long now) {
            if (phase == ChargePhase.READY || phase == ChargePhase.RELEASED) return 1;
            return Mth.clamp((elapsedTicks + Math.max(0, now - receivedAt))
                    / (float) Math.max(1, requiredTicks), 0, 1);
        }
    }

    private record TargetKey(UUID fieldUUID, UUID targetUUID) { }

    private static final class TargetCue {
        final int fieldEntityId;
        final int targetEntityId;
        final ResourceLocation dimension;
        final String phase;
        final long sequence;
        final long createdAt;
        long lastSeenAt;
        long expiresAt;

        TargetCue(int fieldEntityId, int targetEntityId, ResourceLocation dimension,
                  String phase, long sequence, long now) {
            this.fieldEntityId = fieldEntityId;
            this.targetEntityId = targetEntityId;
            this.dimension = dimension;
            this.phase = phase;
            this.sequence = sequence;
            this.createdAt = now;
            this.lastSeenAt = now;
            this.expiresAt = now + (isCaptured(phase) ? TARGET_STATE_TTL : TARGET_BURST_TICKS);
        }
    }

    private static final Map<UUID, Charge> CHARGES = new HashMap<>();
    private static final LinkedHashMap<UUID, Long> FINISHED_CASTS = new LinkedHashMap<>();
    private static final Map<TargetKey, TargetCue> TARGET_CUES = new HashMap<>();
    private static ClientLevel trackedLevel;

    public static void acceptCharge(HurricaneChargeStatePayload payload) {
        if (payload == null) return;
        acceptCharge(payload.castId(), payload.playerUUID(), payload.playerId(), payload.dimension(),
                payload.spellId(), payload.phase().name(), payload.sequence(), payload.elapsedTicks(),
                payload.requiredTicks(), payload.fieldEntityId());
    }

    /** Called by the client network consumer; no client input starts a visual session. */
    public static void acceptCharge(UUID castId, UUID playerUUID, int playerId,
                                    ResourceLocation dimension, ResourceLocation spellId,
                                    String phaseName, long sequence, int elapsedTicks,
                                    int requiredTicks, int fieldEntityId) {
        ClientLevel level = currentLevel();
        if (level == null || castId == null || playerUUID == null || dimension == null
                || spellId == null || (!WIND_HURRICANE.equals(spellId) && !FIRE_HURRICANE.equals(spellId))
                || !level.dimension().location().equals(dimension)
                || !validPlayer(level, playerId, playerUUID)) return;

        String name = phaseName == null ? "" : phaseName.toUpperCase(Locale.ROOT);
        ChargePhase phase = switch (name) {
            case "PREPARING", "CHARGING" -> ChargePhase.PREPARING;
            case "READY" -> ChargePhase.READY;
            case "RELEASED" -> ChargePhase.RELEASED;
            case "CANCELLED", "CANCELED", "STOP" -> ChargePhase.CANCELLED;
            default -> null;
        };
        if (phase == null) return;

        long now = level.getGameTime();
        pruneFinished(now);
        if (phase == ChargePhase.RELEASED || phase == ChargePhase.CANCELLED) {
            Charge active = CHARGES.get(playerUUID);
            if (active == null || !active.castId().equals(castId) || sequence <= active.sequence()) return;
            FINISHED_CASTS.put(castId, now + FINISHED_CAST_TTL);
            trimFinished();
            Charge terminal = new Charge(castId, playerUUID, playerId, dimension, spellId,
                    phase, sequence, active.elapsedTicks(), active.requiredTicks(), fieldEntityId,
                    now, now);
            if (phase == ChargePhase.RELEASED && fieldEntityId < 0) CHARGES.remove(playerUUID);
            else CHARGES.put(playerUUID, terminal);
            return;
        }

        if (FINISHED_CASTS.containsKey(castId)) return;
        Charge previous = CHARGES.get(playerUUID);
        if (previous != null && previous.castId().equals(castId) && sequence <= previous.sequence()) return;
        if (previous != null && !previous.castId().equals(castId)) {
            // The server sequence is monotonic across casts for one player; this
            // rejects a delayed PREPARING update from an older session.
            if (sequence <= previous.sequence()) return;
            FINISHED_CASTS.put(previous.castId(), now + FINISHED_CAST_TTL);
            trimFinished();
        }
        if (previous == null && CHARGES.size() >= MAX_CHARGES) return;
        CHARGES.put(playerUUID, new Charge(castId, playerUUID, playerId, dimension,
                spellId, phase, sequence, Math.max(0, elapsedTicks),
                Math.max(1, requiredTicks), fieldEntityId, now, now));
    }

    /** Called only for server-confirmed capture or release transitions. */
    public static void acceptTarget(int fieldEntityId, UUID fieldUUID, int targetEntityId,
                                    UUID targetUUID, ResourceLocation dimension,
                                    String phaseName, long sequence) {
        ClientLevel level = currentLevel();
        if (level == null || fieldUUID == null || targetUUID == null || dimension == null
                || !level.dimension().location().equals(dimension)) return;
        String phase = phaseName == null ? "" : phaseName.toUpperCase(Locale.ROOT);
        if (!isCaptured(phase) && !phase.equals("RELEASED_TARGET") && !phase.equals("ESCAPED_EDGE")
                && !phase.equals("STOPPED_CAPTURE")) return;

        long now = level.getGameTime();
        TargetKey key = new TargetKey(fieldUUID, targetUUID);
        TargetCue previous = TARGET_CUES.get(key);
        if (previous != null && sequence <= previous.sequence) return;
        if (previous == null && TARGET_CUES.size() >= MAX_TARGETS) {
            evictOldestTerminalTarget();
            if (TARGET_CUES.size() >= MAX_TARGETS) return;
        }
        TargetCue cue = new TargetCue(fieldEntityId, targetEntityId, dimension, phase, sequence, now);
        if (!isCaptured(phase))
            cue.expiresAt = now + TARGET_BURST_TICKS;
        TARGET_CUES.put(key, cue);
    }

    public static void acceptTarget(HurricaneTargetPayload payload) {
        if (payload == null) return;
        acceptTarget(payload.fieldEntityId(), payload.fieldUUID(), payload.targetEntityId(),
                payload.targetUUID(), payload.dimension(), payload.phase().name(), payload.sequence());
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(HurricaneChargeVisuals::tick);
        NeoForge.EVENT_BUS.addListener(HurricaneChargeVisuals::render);
    }

    private static void tick(ClientTickEvent.Post event) {
        ClientLevel level = currentLevel();
        if (level == null) return;
        long now = level.getGameTime();
        pruneFinished(now);
        Minecraft mc = Minecraft.getInstance();

        Iterator<Map.Entry<UUID, Charge>> charges = CHARGES.entrySet().iterator();
        while (charges.hasNext()) {
            Charge charge = charges.next().getValue();
            if (!level.dimension().location().equals(charge.dimension())
                    || !validPlayer(level, charge.playerId(), charge.playerUUID())) {
                charges.remove();
                FINISHED_CASTS.put(charge.castId(), now + FINISHED_CAST_TTL);
                continue;
            }
            if (charge.phase() == ChargePhase.RELEASED) {
                Entity field = level.getEntity(charge.fieldEntityId());
                boolean fieldReady = field instanceof HurricaneFieldEntity hurricane
                        && hurricane.getOwner() != null
                        && charge.playerUUID().equals(hurricane.getOwner().getUUID());
                if (fieldReady || now - charge.receivedAt() >= RELEASE_WAIT_TICKS) charges.remove();
                continue;
            }
            if (charge.phase() == ChargePhase.CANCELLED) {
                if (now - charge.receivedAt() >= CANCEL_FADE_TICKS) charges.remove();
                continue;
            }
            if (now - charge.updatedAt() > CHARGE_KEEPALIVE_TICKS) {
                charges.remove();
                FINISHED_CASTS.put(charge.castId(), now + FINISHED_CAST_TTL);
                continue;
            }
        }

        Iterator<Map.Entry<TargetKey, TargetCue>> targets = TARGET_CUES.entrySet().iterator();
        while (targets.hasNext()) {
            Map.Entry<TargetKey, TargetCue> entry = targets.next();
            TargetCue cue = entry.getValue();
            if (!level.dimension().location().equals(cue.dimension)) { targets.remove(); continue; }
            if (!isCaptured(cue.phase)) {
                if (now >= cue.expiresAt) {
                    Entity fieldEntity = level.getEntity(cue.fieldEntityId);
                    boolean fieldValid = fieldEntity instanceof HurricaneFieldEntity field
                            && field.getUUID().equals(entry.getKey().fieldUUID());
                    if (fieldValid) cue.lastSeenAt = now;
                    else if (now - cue.lastSeenAt > 40) targets.remove();
                }
                continue;
            }
            Entity fieldEntity = level.getEntity(cue.fieldEntityId);
            Entity target = level.getEntity(cue.targetEntityId);
            boolean fieldValid = fieldEntity instanceof HurricaneFieldEntity field
                    && field.getUUID().equals(entry.getKey().fieldUUID());
            boolean targetValid = target != null && target.getUUID().equals(entry.getKey().targetUUID());
            if (fieldValid && targetValid) {
                cue.lastSeenAt = now;
            } else if (now - cue.lastSeenAt > TARGET_STATE_TTL || now >= cue.expiresAt) {
                targets.remove();
            }
        }

        if (mc.player == null) return;
        int sparks = 4;
        for (Charge charge : CHARGES.values()) {
            if (sparks <= 0 || !charge.fire() || charge.phase() == ChargePhase.CANCELLED) continue;
            Player caster = player(level, charge.playerId(), charge.playerUUID());
            if (caster == null || caster.distanceToSqr(mc.player) > 40 * 40) continue;
            Vec3 forward = caster.getLookAngle().normalize();
            Vec3 origin = chargeOrigin(caster, forward);
            double angle = now * 0.38 + charge.castId().hashCode() * 0.0001;
            Vec3 tangent = basis(forward).scale(Math.cos(angle) * 0.05)
                    .add(basis(forward).cross(forward).normalize().scale(Math.sin(angle) * 0.05));
            level.addParticle(FIRE_SPARK, origin.x, origin.y, origin.z,
                    tangent.x, tangent.y + 0.025, tangent.z);
            sparks--;
        }
    }

    private static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || (CHARGES.isEmpty() && TARGET_CUES.isEmpty())) return;
        List<ResourceLocation> frames = HurricaneFieldRenderer.smokeFrames();
        if (frames.isEmpty()) return;

        long now = level.getGameTime();
        Vec3 camera = event.getCamera().getPosition();
        List<Charge> charges = CHARGES.values().stream()
                .filter(charge -> charge.dimension().equals(level.dimension().location()))
                .filter(charge -> {
                    Player caster = player(level, charge.playerId(), charge.playerUUID());
                    return caster != null && caster.distanceToSqr(mc.player) <= 96 * 96;
                })
                .sorted(Comparator.comparingDouble(charge -> {
                    Player caster = player(level, charge.playerId(), charge.playerUUID());
                    return caster == null ? Double.MAX_VALUE : caster.distanceToSqr(mc.player);
                }))
                .limit(MAX_CHARGE_RENDERED).toList();
        List<Map.Entry<TargetKey, TargetCue>> targets = TARGET_CUES.entrySet().stream()
                .filter(entry -> entry.getValue().dimension.equals(level.dimension().location()))
                .filter(entry -> {
                    Entity target = level.getEntity(entry.getValue().targetEntityId);
                    return target != null && target.getUUID().equals(entry.getKey().targetUUID())
                            && target.distanceToSqr(mc.player) <= 96 * 96;
                })
                .sorted(Comparator.comparingDouble(entry -> {
                    Entity target = level.getEntity(entry.getValue().targetEntityId);
                    return target == null ? Double.MAX_VALUE : target.distanceToSqr(mc.player);
                }))
                .limit(MAX_TARGET_RENDERED).toList();
        if (charges.isEmpty() && targets.isEmpty()) return;

        PoseStack poses = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Map<ResourceLocation, RenderType> usedTypes = new HashMap<>();
        for (Charge charge : charges) renderCharge(charge, level, mc, camera, poses, buffers,
                usedTypes, frames, now);
        for (Map.Entry<TargetKey, TargetCue> entry : targets) renderTarget(entry, level, mc,
                camera, poses, buffers, usedTypes, frames, now);
        for (RenderType type : usedTypes.values()) buffers.endBatch(type);
    }

    private static void renderCharge(Charge charge, ClientLevel level, Minecraft mc, Vec3 camera,
                                     PoseStack poses, MultiBufferSource.BufferSource buffers,
                                     Map<ResourceLocation, RenderType> usedTypes,
                                     List<ResourceLocation> frames, long now) {
        Player caster = player(level, charge.playerId(), charge.playerUUID());
        if (caster == null) return;
        float fade = 1;
        if (charge.phase() == ChargePhase.CANCELLED)
            fade = 1 - Mth.clamp((now - charge.receivedAt()) / (float) CANCEL_FADE_TICKS, 0, 1);
        else if (charge.phase() == ChargePhase.RELEASED)
            fade = 1 - Mth.clamp((now - charge.receivedAt()) / (float) RELEASE_WAIT_TICKS, 0, 1);
        if (fade <= 0.01F) return;

        double progress = charge.progress(now);
        double pulse = charge.phase() == ChargePhase.READY ? 0.94 + 0.06 * Math.sin(now * 0.24) : 1;
        double radius = 0.055 + 0.19 * progress;
        double length = 0.12 + 0.48 * progress;
        int count = 8 + (int) Math.round(progress * 20);
        Vec3 forward = caster.getLookAngle().normalize();
        Vec3 side = basis(forward);
        Vec3 up = side.cross(forward).normalize();
        Vec3 origin = chargeOrigin(caster, forward);
        double time = now + charge.sequence() * 0.013;
        double globalOpacity = fade * pulse * (0.66 + 0.34 * progress);
        int seed = charge.castId().hashCode();

        for (int puff = 0; puff < count; puff++) {
            double along = ((puff * 0.61803398875) % 1.0 + time * 0.012) % 1.0;
            double jitter = hashUnit(seed, puff);
            double angle = time * 0.44 + along * Math.PI * 3.5 + jitter * 0.5;
            double radial = radius * (0.32 + 0.68 * along) * (0.83 + jitter * 0.18);
            Vec3 point = origin.add(forward.scale(along * length))
                    .add(side.scale(Math.cos(angle) * radial))
                    .add(up.scale(Math.sin(angle) * radial));
            boolean warm = charge.fire() && jitter < 0.34;
            int r = warm ? 255 : 218;
            int g = warm ? 150 : 238;
            int b = warm ? 77 : 255;
            int alpha = Mth.clamp((int) Math.round((104 + 50 * (float) progress)
                    * (0.84F + (float) jitter * 0.16F) * (float) globalOpacity), 0, 255);
            float halfSize = (float) (0.035 + 0.022 * progress + jitter * 0.012);
            drawPuff(point, halfSize, alpha, r, g, b, puff, seed, time,
                    camera, poses, buffers, usedTypes, frames, mc);
        }
    }

    private static void renderTarget(Map.Entry<TargetKey, TargetCue> entry, ClientLevel level,
                                     Minecraft mc, Vec3 camera, PoseStack poses,
                                     MultiBufferSource.BufferSource buffers,
                                     Map<ResourceLocation, RenderType> usedTypes,
                                     List<ResourceLocation> frames, long now) {
        TargetCue cue = entry.getValue();
        Entity target = level.getEntity(cue.targetEntityId);
        if (target == null || !target.getUUID().equals(entry.getKey().targetUUID())) return;
        HurricaneFieldEntity field = null;
        Entity fieldEntity = level.getEntity(cue.fieldEntityId);
        if (fieldEntity instanceof HurricaneFieldEntity candidate
                && candidate.getUUID().equals(entry.getKey().fieldUUID())) field = candidate;
        boolean fire = field != null && field.isFireHurricane();
        if (isCaptured(cue.phase) && field == null) return;
        double age = now - cue.createdAt;
        double opacity = isCaptured(cue.phase) ? 1
                : 1 - Mth.clamp((now - (cue.expiresAt - TARGET_BURST_TICKS))
                / (double) TARGET_BURST_TICKS, 0, 1);
        if (opacity <= 0.01) return;

        AABB bounds = target.getBoundingBox();
        Vec3 center = new Vec3((bounds.minX + bounds.maxX) * 0.5,
                bounds.minY + bounds.getYsize() * 0.55, (bounds.minZ + bounds.maxZ) * 0.5);
        double baseRadius = Math.max(0.16, target.getBbWidth() * 0.58);
        int count = isCaptured(cue.phase) ? 6 : cue.phase.equals("STOPPED_CAPTURE") ? 4 : 8;
        int seed = entry.getKey().targetUUID().hashCode() ^ entry.getKey().fieldUUID().hashCode();
        Vec3 escape = Vec3.ZERO;
        if (cue.phase.equals("ESCAPED_EDGE") && field != null) {
            escape = new Vec3(target.getX() - field.getX(), 0, target.getZ() - field.getZ());
            if (escape.lengthSqr() < 1.0e-5) escape = new Vec3(1, 0, 0);
            escape = escape.normalize();
        }
        for (int puff = 0; puff < count; puff++) {
            double fraction = (puff + 0.5) / count;
            double angle = age * (isCaptured(cue.phase) ? 0.31 : 0.24)
                    + puff * Math.PI * 2 / count + hashUnit(seed, puff) * 0.25;
            Vec3 point;
            if (isCaptured(cue.phase)) {
                double y = bounds.minY + bounds.getYsize() * (0.22 + 0.60 * fraction);
                point = new Vec3(center.x + Math.cos(angle) * baseRadius, y,
                        center.z + Math.sin(angle) * baseRadius);
            } else if (cue.phase.equals("STOPPED_CAPTURE")) {
                point = center.add(Math.cos(angle) * baseRadius * 0.65, 0.10 + fraction * 0.18,
                        Math.sin(angle) * baseRadius * 0.65);
            } else {
                double lift = 0.18 + fraction * (cue.phase.equals("RELEASED_TARGET") ? 0.85 : 0.48);
                point = center.add(escape.scale(fraction * 0.72)).add(0, lift, 0)
                        .add(Math.cos(angle) * baseRadius * 0.32, 0,
                                Math.sin(angle) * baseRadius * 0.32);
            }
            double jitter = hashUnit(seed + 17, puff);
            boolean warm = fire && jitter < 0.40;
            int r = warm ? 255 : 220;
            int g = warm ? 152 : 239;
            int b = warm ? 79 : 255;
            int alpha = Mth.clamp((int) Math.round((isCaptured(cue.phase) ? 118 : 140)
                    * opacity * (0.88 + jitter * 0.12)), 0, 255);
            float half = (float) (0.045 + Math.min(0.035, target.getBbWidth() * 0.025));
            drawPuff(point, half, alpha, r, g, b, puff, seed, now,
                    camera, poses, buffers, usedTypes, frames, mc);
        }
    }

    private static void drawPuff(Vec3 point, float halfSize, int alpha, int red, int green, int blue,
                                 int puff, int seed, double age, Vec3 camera, PoseStack poses,
                                 MultiBufferSource.BufferSource buffers, Map<ResourceLocation, RenderType> usedTypes,
                                 List<ResourceLocation> frames, Minecraft mc) {
        int frame = Math.floorMod((int) Math.floor(age * 0.24) + puff + seed, frames.size());
        ResourceLocation texture = frames.get(frame);
        RenderType type = usedTypes.computeIfAbsent(texture, RenderType::entityTranslucent);
        VertexConsumer vertices = buffers.getBuffer(type);
        poses.pushPose();
        poses.translate(point.x - camera.x, point.y - camera.y, point.z - camera.z);
        poses.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
        PoseStack.Pose pose = poses.last();
        vertex(vertices, pose, -halfSize, -halfSize, 0, 0, 1, red, green, blue, alpha);
        vertex(vertices, pose, -halfSize, halfSize, 0, 0, 0, red, green, blue, alpha);
        vertex(vertices, pose, halfSize, halfSize, 0, 1, 0, red, green, blue, alpha);
        vertex(vertices, pose, halfSize, -halfSize, 0, 1, 1, red, green, blue, alpha);
        poses.popPose();
    }

    private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z,
                               float u, float v, int red, int green, int blue, int alpha) {
        vertices.addVertex(pose.pose(), x, y, z).setColor(red, green, blue, alpha).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0, 0, 1);
    }

    private static Vec3 chargeOrigin(Player player, Vec3 forward) {
        Vec3 side = basis(forward);
        double handSide = player.getMainArm() == HumanoidArm.RIGHT ? 0.24 : -0.24;
        return player.getEyePosition().add(0, -0.34, 0)
                .add(side.scale(handSide)).add(forward.scale(0.34));
    }

    private static Vec3 basis(Vec3 forward) {
        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        if (side.lengthSqr() < 1.0e-6) side = new Vec3(1, 0, 0);
        return side.normalize();
    }

    private static boolean validPlayer(ClientLevel level, int playerId, UUID playerUUID) {
        return player(level, playerId, playerUUID) != null;
    }

    private static Player player(ClientLevel level, int playerId, UUID playerUUID) {
        Entity entity = level.getEntity(playerId);
        return entity instanceof Player player && player.getUUID().equals(playerUUID) ? player : null;
    }

    private static boolean isCaptured(String phase) { return "CAPTURED".equals(phase); }

    private static double hashUnit(int seed, int index) {
        long value = seed * 0x9E3779B97F4A7C15L + index * 0xBF58476D1CE4E5B9L;
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return (value & 0x00FFFFFFFFFFFFFFL) / (double) 0x0100000000000000L;
    }

    private static ClientLevel currentLevel() {
        ClientLevel current = Minecraft.getInstance().level;
        if (trackedLevel != current) {
            CHARGES.clear();
            FINISHED_CASTS.clear();
            TARGET_CUES.clear();
            trackedLevel = current;
        }
        return current;
    }

    private static void pruneFinished(long now) {
        FINISHED_CASTS.values().removeIf(expires -> expires <= now);
    }

    private static void trimFinished() {
        while (FINISHED_CASTS.size() > MAX_FINISHED_CASTS) {
            UUID oldest = FINISHED_CASTS.keySet().iterator().next();
            FINISHED_CASTS.remove(oldest);
        }
    }

    private static void evictOldestTerminalTarget() {
        TargetKey oldest = TARGET_CUES.entrySet().stream()
                .filter(entry -> !isCaptured(entry.getValue().phase))
                .min(Comparator.comparingLong(entry -> entry.getValue().createdAt))
                .map(Map.Entry::getKey).orElse(null);
        if (oldest != null) TARGET_CUES.remove(oldest);
    }

    private HurricaneChargeVisuals() { }
}
