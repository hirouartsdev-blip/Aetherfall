package dev.arcanum.visualbridge.client;

import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import dev.arcanum.visualbridge.network.ImpactVisualPayload;
import dev.arcanum.visualbridge.visual.VisualProfile;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.SpellVisualKey;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.ArrayList;
import java.util.List;

/** Client particles use Iron's providers directly; no damage, explosion or entity spawning. */
public final class FlightVisuals {
    private static ClientLevel budgetLevel;
    private static long budgetTick = Long.MIN_VALUE;
    private static int trailUsed;
    private static int impactUsed;
    private static long flightTicks;
    private static long impacts;
    private static final ConcurrentHashMap<Integer, LongAdder> FAMILY_FLIGHTS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, LongAdder> FAMILY_IMPACTS = new ConcurrentHashMap<>();
    private static final List<PendingCrush> CRUSHES = new ArrayList<>();
    public static long familyFlights(int mask) {
        LongAdder count = FAMILY_FLIGHTS.get(mask);
        return count == null ? 0 : count.sum();
    }
    public static long familyImpacts(int mask) {
        LongAdder count = FAMILY_IMPACTS.get(mask);
        return count == null ? 0 : count.sum();
    }

    public static long flightTicks() { return flightTicks; }
    public static long impactCount() { return impacts; }

    public static void tick(EntityProjectileSpell projectile, VisualProfile profile) {
        var minecraft = Minecraft.getInstance();
        if (!(projectile.level() instanceof ClientLevel level) || !near(minecraft, projectile.position())) return;
        resetBudget(level);
        flightTicks++;
        SpellVisualKey action = SpellVisualKey.parse(profile.visualKey());
        var style = action == null ? ElementalStyle.fromKey(profile.visualKey()) : action.elements();
        if (style == null) return;
        FAMILY_FLIGHTS.computeIfAbsent(style.mask(), ignored -> new LongAdder()).increment();
        if (action != null) {
            // Hurricane's authoritative field is emitted from the caster by
            // TornadoController. Drawing another projectile-sized vortex here
            // would put a second funnel in front of the real growing tornado.
            if (action.action() == SpellVisualKey.Action.CRUSH) crushFlight(level, projectile, profile, style);
            return;
        }
        if (style.mask() != ElementalStyle.FIRE) {
            elementalFlight(level, projectile, profile, style);
            return;
        }
        Vec3 motion = projectile.getDeltaMovement();
        Vec3 backward = motion.normalize().scale(-0.06);
        Vec3 center = projectile.position().add(0, projectile.getBbHeight() * 0.5, 0)
                .add(ProjectilePresentation.offset(projectile, projectile.tickCount));
        int samples = Mth.clamp((int) Math.ceil(motion.length() * 3), 2, 8);
        // Split gets distinct models; divide the trail budget instead of inventing more projectiles.
        int density = Math.max(1, (int) Math.ceil(profile.intensity() * 2 / Math.sqrt(profile.projectileCount())));
        density = Math.min(density, 3);
        double spread = profile.radius() * BridgeConfig.SIZE_MULTIPLIER.get() * 0.30;
        for (int sample = 0; sample < samples; sample++) {
            Vec3 point = center.subtract(motion.scale(sample / (double) samples));
            for (int n = 0; n < density; n++) {
                Vec3 offset = jitter(level, spread);
                if (!emit(level, IronVisualResources.fire(), point.add(offset), backward, false)) return;
            }
            if (!emit(level, IronVisualResources.fierySmoke(), point.add(jitter(level, spread)),
                    new Vec3(backward.x, 0.015, backward.z), false)) return;
        }
        emit(level, IronVisualResources.embers(), center.add(jitter(level, spread)),
                backward.add(jitter(level, 0.025)), false);
        if (projectile.tickCount % 3 == 0) {
            emit(level, ParticleTypes.SMOKE, center.subtract(motion.scale(0.5)), new Vec3(0, 0.035, 0), false);
        }
    }

    public static void impact(ImpactVisualPayload payload) {
        var minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (!BridgeConfig.ENABLED.get() || level == null
                || !level.dimension().location().equals(payload.dimension())
                || !near(minecraft, payload.position())
                || !Double.isFinite(payload.position().lengthSqr())
                || !Float.isFinite(payload.radius()) || !Float.isFinite(payload.intensity())) return;
        resetBudget(level);
        SpellVisualKey action = SpellVisualKey.parse(payload.visualKey());
        var style = action == null ? ElementalStyle.fromKey(payload.visualKey()) : action.elements();
        if (style == null) return;
        impacts++;
        FAMILY_IMPACTS.computeIfAbsent(style.mask(), ignored -> new LongAdder()).increment();
        if (action != null) {
            if (action.action() == SpellVisualKey.Action.CRUSH) {
                if (CRUSHES.size() >= 64) CRUSHES.removeFirst();
                CRUSHES.add(new PendingCrush(payload, level, level.getGameTime(), style));
            }
            // The traveling vortex is already the impact presentation. A fire
            // layer changes its particles; it must not add a second blast orb.
            return;
        }
        if (style.mask() != ElementalStyle.FIRE) {
            elementalImpact(level, payload, style);
            return;
        }
        float radius = Mth.clamp(payload.radius() * 2.0f * BridgeConfig.SIZE_MULTIPLIER.get().floatValue(), 0.5f, 2.5f);
        int count = Mth.clamp((int) (22 * payload.intensity() / Math.sqrt(Math.max(1, payload.projectileCount()))), 12, 44);
        Vec3 center = payload.position();
        emit(level, IronVisualResources.blastwave(radius), center, Vec3.ZERO, true);
        for (int n = 0; n < count; n++) {
            Vec3 direction = jitter(level, 1).normalize();
            Vec3 point = center.add(direction.scale(level.random.nextDouble() * radius * 0.18));
            Vec3 movement = direction.scale(0.05 + level.random.nextDouble() * 0.15 * radius);
            if (!emit(level, IronVisualResources.fire(), point, movement, true)) return;
            if (!emit(level, IronVisualResources.fierySmoke(), point, movement.scale(0.55).add(0, 0.035, 0), true)) return;
            if (!emit(level, IronVisualResources.sparks(), point, movement.scale(1.5), true)) return;
        }
        // Longer Ignite visually leaves more embers, without extending projectile or particle mechanics.
        int embers = Mth.clamp(payload.durationTicks() / 10, 3, 16);
        for (int n = 0; n < embers; n++) {
            emit(level, IronVisualResources.embers(), center.add(jitter(level, radius * 0.25)),
                    new Vec3(0, 0.03, 0).add(jitter(level, 0.05)), true);
        }
    }

    /** Expensive visual action phases are client-only and never delay the Ars resolver. */
    public static void tickClient(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) { CRUSHES.clear(); return; }
        resetBudget(level);
        long now = level.getGameTime();
        CRUSHES.removeIf(sequence -> sequence.level() != level || now - sequence.born() > 48
                || !near(minecraft, sequence.payload().position()));
        for (PendingCrush sequence : List.copyOf(CRUSHES)) {
            int age = (int) (now - sequence.born());
            Vec3 center = sequence.payload().position();
            if (age < 8) {
                if (age % 2 == 0) crushTelegraph(level, center, sequence.style(), sequence.radius());
                continue;
            }
            if (age == 8) dropCrushMass(level, sequence);
            if (age == 24) crushLanding(level, sequence);
        }
    }

    private static void crushFlight(ClientLevel level, EntityProjectileSpell projectile,
                                    VisualProfile profile, ElementalStyle style) {
        Vec3 motion = projectile.getDeltaMovement();
        Vec3 center = projectile.position().add(0, projectile.getBbHeight() * .45, 0)
                .add(ProjectilePresentation.offset(projectile, projectile.tickCount));
        BlockState state = crushBlock(style);
        int fragments = Mth.clamp(1 + (projectile.tickCount % 4 == 0 ? 2 : 0), 1, 3);
        for (int n = 0; n < fragments; n++) {
            Vec3 offset = jitter(level, profile.radius() * .10);
            if (!emit(level, new BlockParticleOption(ParticleTypes.BLOCK, state), center.add(offset),
                    motion.normalize().scale(-.025).add(jitter(level, .015)), false)) return;
        }
    }

    private static void crushTelegraph(ClientLevel level, Vec3 center, ElementalStyle style, float radius) {
        int points = Mth.clamp(8 + (int) (radius * 2), 8, 14);
        double ring = Mth.clamp(radius * .65, .55, 1.8);
        for (int n = 0; n < points; n++) {
            double angle = n * Math.PI * 2 / points;
            Vec3 point = center.add(Math.cos(angle) * ring, .05, Math.sin(angle) * ring);
            ParticleOptions particle = style.has(ElementalStyle.FIRE)
                    ? IronVisualResources.fog(.95f, .34f, .11f, .16f)
                    : IronVisualResources.fog(.64f, .57f, .45f, .16f);
            if (!emit(level, particle, point, new Vec3(0, .012, 0), true)) return;
        }
    }

    private static void dropCrushMass(ClientLevel level, PendingCrush sequence) {
        Vec3 center = sequence.payload().position();
        Vec3 fall = new Vec3(0, -.06, 0);
        if (impactUsed < BridgeConfig.IMPACT_BUDGET.get()) {
            impactUsed++;
            level.addParticle(IronVisualResources.fallingBlock(crushBlock(sequence.style()), fall),
                    center.x, center.y + 6.5, center.z, 0, 0, 0);
        }
        if (sequence.style().has(ElementalStyle.FIRE)) {
            for (int n = 0; n < 5; n++) emit(level, IronVisualResources.fire(),
                    center.add(jitter(level, .35)).add(0, 5.5, 0), fall, true);
        }
    }

    private static void crushLanding(ClientLevel level, PendingCrush sequence) {
        Vec3 center = sequence.payload().position();
        float radius = Mth.clamp(sequence.radius() * .7f, .6f, 1.8f);
        emit(level, IronVisualResources.shockwave(.68f, .56f, .38f, radius), center, Vec3.ZERO, true);
        for (int n = 0; n < 12; n++) {
            Vec3 velocity = jitter(level, 1).normalize().scale(.08 + level.random.nextDouble() * .12);
            emit(level, new BlockParticleOption(ParticleTypes.BLOCK, crushBlock(sequence.style())),
                    center.add(jitter(level, .25)), velocity, true);
        }
        if (sequence.style().has(ElementalStyle.FIRE)) {
            emit(level, IronVisualResources.blastwave(1f, .35f, .12f, radius), center, Vec3.ZERO, true);
            for (int n = 0; n < 8; n++) emit(level, IronVisualResources.embers(),
                    center.add(jitter(level, .35)), new Vec3(0, .08, 0), true);
        }
    }

    private static BlockState crushBlock(ElementalStyle style) {
        if (style.has(ElementalStyle.FIRE)) return Blocks.MAGMA_BLOCK.defaultBlockState();
        if (style.has(ElementalStyle.ICE)) return Blocks.PACKED_ICE.defaultBlockState();
        if (style.has(ElementalStyle.EARTH)) return Blocks.COBBLESTONE.defaultBlockState();
        return Blocks.ANVIL.defaultBlockState();
    }

    private record PendingCrush(ImpactVisualPayload payload, ClientLevel level, long born, ElementalStyle style) {
        float radius() { return payload.radius(); }
    }

    private static boolean near(Minecraft minecraft, Vec3 position) {
        if (minecraft.player == null) return false;
        int distance = BridgeConfig.MAX_DISTANCE.get();
        return minecraft.gameRenderer.getMainCamera().getPosition().distanceToSqr(position) <= distance * distance;
    }

    private static ParticleOptions familyParticle(int family, int phase) {
        return switch (family) {
            case ElementalStyle.FIRE -> phase == 0 ? IronVisualResources.fire() : IronVisualResources.embers();
            case ElementalStyle.ICE -> phase == 0 ? IronVisualResources.snowDust() : IronVisualResources.snow();
            case ElementalStyle.NATURE -> phase == 0 ? IronVisualResources.pollen()
                    : new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_LEAVES.defaultBlockState());
            case ElementalStyle.HOLY -> phase == 0 ? IronVisualResources.sparks(1, .82f, .34f) : IronVisualResources.cleanse();
            case ElementalStyle.TIME -> phase == 0 ? IronVisualResources.sparks(.82f, .7f, 1) : IronVisualResources.temporalMote();
            case ElementalStyle.WIND -> phase == 0 ? ParticleTypes.CLOUD
                    : ParticleTypes.SMALL_GUST;
            case ElementalStyle.WATER -> phase == 0 ? ParticleTypes.BUBBLE : ParticleTypes.BUBBLE_POP;
            case ElementalStyle.LIGHTNING -> IronVisualResources.lightning();
            case ElementalStyle.EARTH -> phase == 0
                    ? new BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState())
                    : new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GRAVEL.defaultBlockState());
            case ElementalStyle.GRAVITY -> phase == 0 ? IronVisualResources.ender() : IronVisualResources.fog(.32f, .12f, .50f, .32f);
            case ElementalStyle.SUMMONING -> phase == 0 ? IronVisualResources.wisp() : IronVisualResources.portalFrame();
            case ElementalStyle.NECROMANCY -> phase == 0 ? IronVisualResources.blood() : IronVisualResources.wisp();
            case ElementalStyle.ARCANE -> phase == 0 ? IronVisualResources.arcane() : IronVisualResources.sparks(.62f, .48f, 1);
            case ElementalStyle.BLOOD -> phase == 0 ? IronVisualResources.blood() : IronVisualResources.bloodGround();
            case ElementalStyle.POISON -> phase == 0 ? IronVisualResources.acid() : IronVisualResources.acidBubble();
            default -> phase == 0 ? IronVisualResources.ender() : IronVisualResources.fog(.32f, .12f, .50f, .32f);
        };
    }
    private static void elementalFlight(ClientLevel level, EntityProjectileSpell projectile,
                                        VisualProfile profile, ElementalStyle style) {
        Vec3 movement = projectile.getDeltaMovement(), direction = movement.normalize();
        Vec3 center = projectile.position().add(0, projectile.getBbHeight() * .5, 0)
                .add(ProjectilePresentation.offset(projectile, projectile.tickCount));
        int samples = Mth.clamp((int)Math.ceil(movement.length() * 3), 2, 8);
        var layers = style.layers();
        for (int sample = 0; sample < samples; sample++) {
            Vec3 point = center.subtract(movement.scale(sample / (double)samples));
            // Cycle layers; adding schools never grants another entire particle budget.
            int family = layers.get(Math.floorMod(projectile.tickCount + sample, layers.size()));
            Vec3 offset = jitter(level, profile.radius() * .22);
            if (!emit(level, familyParticle(family, projectile.tickCount % 3 == 0 ? 1 : 0),
                    point.add(offset), direction.scale(-.025).add(offset.scale(.04)), false)) return;
        }
        if (style.has(ElementalStyle.FIRE) && style.has(ElementalStyle.ICE) && projectile.tickCount % 2 == 0)
            emit(level, ParticleTypes.CLOUD, center, new Vec3(0, .025, 0), false);
    }
    private static void elementalImpact(ClientLevel level, ImpactVisualPayload payload, ElementalStyle style) {
        float radius = Mth.clamp(payload.radius() * 2 * BridgeConfig.SIZE_MULTIPLIER.get().floatValue(), .5f, 2.5f);
        int count = Mth.clamp((int)(26 * payload.intensity() / Math.sqrt(Math.max(1, payload.projectileCount()))), 12, 44);
        var layers = style.layers();
        for (int family : layers) {
            if (family == ElementalStyle.HOLY) emit(level, IronVisualResources.blastwave(1, .82f, .34f, radius), payload.position(), Vec3.ZERO, true);
            if (family == ElementalStyle.FIRE) emit(level, IronVisualResources.blastwave(radius), payload.position(), Vec3.ZERO, true);
        }
        for (int n = 0; n < count; n++) {
            int family = layers.get(n % layers.size());
            Vec3 direction = jitter(level, 1).normalize();
            Vec3 point = payload.position().add(direction.scale(radius * .12));
            Vec3 velocity = direction.scale(.07 + level.random.nextDouble() * .12 * radius);
            if (!emit(level, familyParticle(family, n % 2), point, velocity, true)) return;
            if (family == ElementalStyle.ICE && !emit(level,
                    new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLUE_ICE.defaultBlockState()), point, velocity, true)) return;
        }
        if (style.has(ElementalStyle.FIRE) && style.has(ElementalStyle.ICE))
            for (int n = 0; n < 8; n++) if (!emit(level, ParticleTypes.CLOUD, payload.position().add(jitter(level, radius * .2)),
                    new Vec3(0, .045, 0), true)) return;
    }

    private static void resetBudget(ClientLevel level) {
        if (budgetLevel != level || budgetTick != level.getGameTime()) {
            budgetLevel = level;
            budgetTick = level.getGameTime();
            trailUsed = 0;
            impactUsed = 0;
        }
    }

    private static boolean emit(ClientLevel level, ParticleOptions particle, Vec3 position, Vec3 velocity, boolean impact) {
        if (impact) {
            if (impactUsed >= BridgeConfig.IMPACT_BUDGET.get()) return false;
            impactUsed++;
        } else {
            if (trailUsed >= BridgeConfig.TRAIL_BUDGET.get()) return false;
            trailUsed++;
        }
        // Normal particle option/distance behavior remains controlled by Minecraft.
        level.addParticle(particle, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z);
        return true;
    }

    private static Vec3 jitter(ClientLevel level, double size) {
        return new Vec3((level.random.nextDouble() * 2 - 1) * size,
                (level.random.nextDouble() * 2 - 1) * size,
                (level.random.nextDouble() * 2 - 1) * size);
    }
    private FlightVisuals() {}
}
