package dev.arcanum.visualbridge.server;

import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.SpellDamageEvent;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.spell.SpellStats;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectCrush;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.arcanum.visualbridge.common.spell.CrushRules;
import dev.arcanum.visualbridge.network.CrushMarkPayload;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.SpellSemantics;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Delays only Crush's living-target damage. Ars retains its recipe, cost and block/item behavior. */
public final class CrushController {
    private static final Map<Long, Sequence> ACTIVE = new ConcurrentHashMap<>();
    private static final AtomicLong NEXT_SEQUENCE = new AtomicLong();
    private static final AtomicLong IMPACT_SOUNDS = new AtomicLong();
    private static boolean registered;

    private CrushController() {}

    public static void register() {
        if (registered) return;
        NeoForge.EVENT_BUS.register(CrushController.class);
        registered = true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeEffect(EffectResolveEvent.Pre event) {
        if (event.isCanceled() || event.resolveEffect != EffectCrush.INSTANCE || event.spell == null
                || event.spellStats == null || event.context == null || event.resolver == null
                || !(event.world instanceof ServerLevel level)
                || !(event.rayTraceResult instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof LivingEntity target)
                || event.shooter == null || !event.shooter.isAlive()) return;

        // Sensitive is Ars's item-processing branch, even when the ray hits a living entity.
        // Entity listeners execute after Pre in Ars. Let that complete native pipeline handle
        // protected/custom targets so delaying the damage cannot bypass their resolve policy.
        if (event.spellStats.isSensitive()
                || target.getCapability(CapabilityRegistry.ENTITY_SPELL_RESOLVE_CAP) != null) return;

        Vec3 center = new Vec3(target.getX(), target.getBoundingBox().minY, target.getZ());
        double radius = CrushRules.radius(CrushConfig.BASE_RADIUS.get(), CrushConfig.RADIUS_PER_AOE.get(),
                CrushConfig.MAX_RADIUS.get(), event.spellStats.getAoeMultiplier());
        if (!(radius > 0) || !Double.isFinite(radius)) return;

        ElementalStyle style = ElementalStyle.fromElements(SpellSemantics.classify(
                VisualProfiles.describe(event.spell)).elements());
        int elementMask = style == null ? ElementalStyle.EARTH : style.mask();
        // The original resolver continues to later glyphs immediately. Freeze Crush's index,
        // caster tool and context now; never resume that recipe or charge its mana a second time.
        SpellResolver savedResolver = event.resolver.clone();
        Sequence sequence = new Sequence(NEXT_SEQUENCE.incrementAndGet(), level, event.shooter, target,
                center, radius, event.spellStats, savedResolver.spellContext, savedResolver,
                elementMask, level.getGameTime());
        ACTIVE.put(sequence.id, sequence);
        send(sequence, CrushMarkPayload.MARK, CrushRules.MARK_TICKS);

        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        for (Sequence sequence : new ArrayList<>(ACTIVE.values())) {
            if (sequence.level.getServer() != event.getServer()) continue;
            if (!sequence.caster.isAlive() || sequence.caster.isRemoved() || sequence.caster.level() != sequence.level
                    || !sequence.target.isAlive() || sequence.target.isRemoved() || sequence.target.level() != sequence.level) {
                cancel(sequence);
                continue;
            }
            long age = sequence.level.getGameTime() - sequence.born;
            if (sequence.phase == CrushMarkPayload.MARK) {
                if (age >= CrushRules.MARK_TICKS) {
                    if (!inside(sequence)) { cancel(sequence); continue; }
                    sequence.phase = CrushMarkPayload.FALL;
                    sequence.phaseStarted = sequence.level.getGameTime();
                    send(sequence, CrushMarkPayload.FALL, CrushRules.FALL_TICKS);
                }
            } else if (sequence.phase == CrushMarkPayload.FALL) {
                if (!inside(sequence)) { cancel(sequence); continue; }
                long fallAge = sequence.level.getGameTime() - sequence.phaseStarted;
                if (fallAge >= CrushRules.FALL_TICKS) {
                    // A listener attached during the reaction window must not be bypassed either.
                    if (sequence.target.getCapability(CapabilityRegistry.ENTITY_SPELL_RESOLVE_CAP) != null) {
                        cancel(sequence); continue;
                    }
                    EntityHitResult impact = new EntityHitResult(sequence.target);
                    sequence.resolver.hitResult = impact;
                    EffectCrush.INSTANCE.onResolveEntity(impact, sequence.level,
                            sequence.caster, sequence.stats, sequence.context, sequence.resolver);
                    NeoForge.EVENT_BUS.post(new EffectResolveEvent.Post(sequence.level, sequence.caster,
                            impact, sequence.resolver.spell, sequence.context, EffectCrush.INSTANCE,
                            sequence.stats, sequence.resolver));
                    sequence.phase = CrushMarkPayload.IMPACT;
                    sequence.phaseStarted = sequence.level.getGameTime();
                    send(sequence, CrushMarkPayload.IMPACT, CrushRules.RESULT_TICKS);
                    if (sequence.damageResolved && !sequence.impactSoundPlayed) {
                        sequence.impactSoundPlayed = true;
                        sequence.level.playSound(null, sequence.target.getX(), sequence.target.getY(), sequence.target.getZ(),
                                SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1.0F, 0.9F);
                        IMPACT_SOUNDS.incrementAndGet();
                    }
                }
            } else if (sequence.phase == CrushMarkPayload.IMPACT
                    && sequence.level.getGameTime() - sequence.phaseStarted >= CrushRules.RESULT_TICKS) {
                ACTIVE.remove(sequence.id, sequence);
            }
        }
    }

    /** Only successful Ars spell damage qualifies as the audible impact. */
    @SubscribeEvent
    public static void spellDamageResolved(SpellDamageEvent.Post event) {
        for (Sequence sequence : ACTIVE.values()) {
            if (sequence.phase == CrushMarkPayload.FALL && sequence.caster == event.caster
                    && sequence.target == event.target && sequence.context == event.context
                    && event.damage > 0) {
                sequence.damageResolved = true;
                return;
            }
        }
    }

    private static boolean inside(Sequence sequence) {
        return CrushRules.insideMark(sequence.target.getX(), sequence.target.getZ(),
                sequence.center.x, sequence.center.z, sequence.radius);
    }

    private static void cancel(Sequence sequence) {
        if (ACTIVE.remove(sequence.id, sequence)) send(sequence, CrushMarkPayload.CANCEL, CrushRules.RESULT_TICKS);
    }

    private static void send(Sequence sequence, int phase, int remaining) {
        ResourceLocation dimension = sequence.level.dimension().location();
        CrushMarkPayload payload = new CrushMarkPayload(dimension, sequence.target.getId(), sequence.center,
                (float) sequence.radius, phase, Math.max(0, remaining), sequence.elementMask, sequence.id);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sequence.target, payload);
        // The caster is already tracking the target when its projectile resolves nearby.
        // Sending directly as well duplicates every phase packet on that same client.
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) { cancelFor(event.getEntity()); }
    @SubscribeEvent public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) { cancelFor(event.getEntity()); }
    private static void cancelFor(LivingEntity entity) {
        for (Sequence sequence : new ArrayList<>(ACTIVE.values()))
            if (sequence.caster.getUUID().equals(entity.getUUID()) || sequence.target.getUUID().equals(entity.getUUID())) cancel(sequence);
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        ACTIVE.values().removeIf(sequence -> sequence.level.getServer() == event.getServer());
    }

    public static int activeCount() { return ACTIVE.size(); }
    public static long impactSounds() { return IMPACT_SOUNDS.get(); }

    private static final class Sequence {
        final long id, born;
        final ServerLevel level;
        final LivingEntity caster, target;
        final Vec3 center;
        final double radius;
        final SpellStats stats;
        final SpellContext context;
        final SpellResolver resolver;
        final int elementMask;
        int phase = CrushMarkPayload.MARK;
        long phaseStarted;
        boolean damageResolved, impactSoundPlayed;
        Sequence(long id, ServerLevel level, LivingEntity caster, LivingEntity target, Vec3 center,
                 double radius, SpellStats stats, SpellContext context, SpellResolver resolver,
                 int elementMask, long born) {
            this.id = id; this.level = level; this.caster = caster; this.target = target; this.center = center;
            this.radius = radius; this.stats = stats; this.context = context; this.resolver = resolver;
            this.elementMask = elementMask; this.born = born; this.phaseStarted = born;
        }
    }
}
