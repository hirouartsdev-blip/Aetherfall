package dev.arcanum.visualbridge.sustained;

import com.hollingsworth.arsnouveau.api.event.SpellCostCalcEvent;
import com.hollingsworth.arsnouveau.api.registry.GlyphRegistry;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.spell.SpellTier;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAOE;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentDampen;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.arcanum.visualbridge.network.SustainedChannelPayload;
import dev.arcanum.visualbridge.network.SustainedStatePayload;
import dev.arcanum.visualbridge.physics.MagicPhysics;
import dev.arcanum.visualbridge.progression.BridgeAttributes;
import dev.arcanum.visualbridge.progression.ManaOrigins;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/** Main-thread, server-owned sustained spells. No client target or radius is trusted. */
public final class SustainedController {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue WARD_MANA_PER_SECOND, HEAL_MANA_PER_SECOND;
    public static final ModConfigSpec.DoubleValue BASE_RADIUS, AOE_RADIUS_STEP, IMPACT_MANA_PER_DAMAGE;
    public static final ModConfigSpec.DoubleValue MAX_IMPACT_MANA, TARGET_RANGE;
    public static final ModConfigSpec.IntValue MAX_CHANNELS;
    static {
        var builder = new ModConfigSpec.Builder().push("sustainedSpells");
        ENABLED = builder.define("enabled", true);
        WARD_MANA_PER_SECOND = builder.comment("Base Ars mana per second; native recipe complexity increases maintenance, and native discounts still apply.")
                .defineInRange("wardManaPerSecond", 3.0, 0.5, 1000.0);
        HEAL_MANA_PER_SECOND = builder.defineInRange("healManaPerSecond", 5.0, 1.0, 1000.0);
        BASE_RADIUS = builder.defineInRange("baseWardRadius", 3.0, 1.0, 8.0);
        AOE_RADIUS_STEP = builder.defineInRange("aoeRadiusStep", 1.0, 0.0, 3.0);
        IMPACT_MANA_PER_DAMAGE = builder.comment("Additional mana per intercepted native attack damage point; minimum one per impact.")
                .defineInRange("impactManaPerDamage", 0.65, 0.1, 10.0);
        MAX_IMPACT_MANA = builder.defineInRange("maximumImpactMana", 40.0, 1.0, 1000.0);
        TARGET_RANGE = builder.comment("Initial server ally raycast and maximum ongoing owner-to-target distance. Aim is not checked again.")
                .defineInRange("targetRange", 32.0, 4.0, 32.0);
        MAX_CHANNELS = builder.defineInRange("maximumChannels", 32, 1, 128);
        builder.pop(); SPEC = builder.build();
    }

    private static final int HEARTBEAT_TIMEOUT = 30;
    private static final Map<UUID, Channel> CHANNELS = new HashMap<>();
    // Only the exact native cast that created a channel may skip its one-time Ars expenditure.
    private static final Map<SpellContext, UUID> CONVERTED_NATIVE_CASTS = new WeakHashMap<>();
    private static final Map<UUID, Reflection> REFLECTIONS = new HashMap<>();
    private static final Set<UUID> DIMENSION_RELEASE_REQUIRED = new HashSet<>();
    private static final Comparator<Channel> CHANNEL_ORDER = Comparator.comparing(channel -> channel.owner.getUUID());
    private static long channelTicks, healedPulses, reflectedProjectiles, blockedAttacks, stoppedChannels;
    private static double manaDrained;
    private static int projectileChecks;

    public static void handle(SustainedChannelPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) request(player, payload.active(), payload.hand());
        });
    }

    public static void request(ServerPlayer owner, boolean active, InteractionHand hand) {
        if (!active) {
            DIMENSION_RELEASE_REQUIRED.remove(owner.getUUID());
            stop(owner); return;
        }
        if (DIMENSION_RELEASE_REQUIRED.contains(owner.getUUID())) { inactive(owner); return; }
        Channel current = CHANNELS.get(owner.getUUID());
        if (current != null) {
            if (current.hand == hand) current.keepalive = owner.getServer().getTickCount();
            else stop(owner);
            return;
        }
        if (!ENABLED.get() || !usable(owner) || !hasManaOrigin(owner) || CHANNELS.size() >= MAX_CHANNELS.get()) {
            inactive(owner); return;
        }
        Selected selected = selected(owner, hand);
        if (selected == null || !bookAllows(owner, selected)) { inactive(owner); return; }
        var resolver = new SpellResolver(SpellContext.fromEntity(selected.spell, owner, selected.stack));
        if (!resolver.canCast(owner) || resolver.postEvent().isCanceled()) { inactive(owner); return; }
        LivingEntity target = selected.recipe.self() ? owner : initialTarget(owner, selected.recipe.kind());
        if (target == null || !usable(target) || (selected.recipe.kind() == SustainedRecipe.Kind.WIND_WARD
                && !friendlyAtActivation(owner, target))) { inactive(owner); return; }
        int amplify = selected.spell.getBuffsAtIndex(1, owner, AugmentAmplify.INSTANCE);
        int dampen = selected.spell.getBuffsAtIndex(1, owner, AugmentDampen.INSTANCE);
        int aoe = selected.spell.getBuffsAtIndex(1, owner, AugmentAOE.INSTANCE);
        double power = Math.clamp((1 + 0.35 * amplify - 0.35 * dampen)
                * BridgeAttributes.value(owner, BridgeAttributes.WIND_POWER, 1), 0.25, 3);
        double radius = Math.clamp(BASE_RADIUS.get() + AOE_RADIUS_STEP.get() * aoe, 1, 8);
        // Ars owns discounts and surcharges; a successfully resolved zero is legitimate.
        int rawCost = selected.spell.getCost(), resolvedCost = resolver.getResolveCost();
        if (rawCost < 0 || resolvedCost < 0) { inactive(owner); return; }
        double factor = resolvedCost / (double) Math.max(1, rawCost);
        double baseCost = Math.max(1, new Spell(selected.spell.unsafeList().get(0), selected.spell.unsafeList().get(1)).getCost());
        double complexity = Math.clamp(rawCost / baseCost, 0.25, 8);
        double perSecond = selected.recipe.kind() == SustainedRecipe.Kind.WIND_WARD
                ? WARD_MANA_PER_SECOND.get() : HEAL_MANA_PER_SECOND.get();
        var channel = new Channel(owner, target, selected, radius, power, perSecond * complexity * factor / 20, factor);
        var mana = CapabilityRegistry.getMana(owner);
        if (!Double.isFinite(factor) || !Double.isFinite(channel.manaPerTick) || channel.manaPerTick < 0
                || mana == null || !Double.isFinite(mana.getCurrentMana()) || mana.getCurrentMana() < 0
                || mana.getCurrentMana() < channel.manaPerTick) {
            inactive(owner); return;
        }
        channel.admitted.add(target.getUUID());
        channel.admitted.add(owner.getUUID());
        Vec3 center = center(target);
        for (LivingEntity ally : owner.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius)))
            if (usable(ally) && inside(ally, center, radius) && friendlyAtActivation(owner, ally)) channel.admitted.add(ally.getUUID());
        CHANNELS.put(owner.getUUID(), channel);
        send(channel, true);
    }

    /** Fallback for an actual native Ars book resolve, with a server raycast rather than its packet target. */
    public static void resolveNativeWard(ServerPlayer player, SpellContext context) {
        if (context == null || isActive(player)) return;
        var recipe = SustainedRecipe.parse(context.getSpell());
        if (recipe == null || recipe.kind() != SustainedRecipe.Kind.WIND_WARD) return;
        var nativeIds = context.getSpell().unsafeList().stream().map(part -> part.getRegistryName()).toList();
        ItemStack tool = context.getCasterTool();
        for (InteractionHand hand : InteractionHand.values())
            if (ItemStack.isSameItemSameComponents(tool, player.getItemInHand(hand))
                    && SustainedRecipe.isSustainedBook(player.getItemInHand(hand))) {
                Selected selected = selected(player, hand);
                if (selected == null || !selected.ids.equals(nativeIds)) continue;
                request(player, true, hand);
                Channel converted = CHANNELS.get(player.getUUID());
                if (converted != null && converted.hand == hand && converted.ids.equals(nativeIds))
                    CONVERTED_NATIVE_CASTS.put(context, player.getUUID());
                return;
            }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void nativeChannelExpenditure(SpellCostCalcEvent.Post event) {
        UUID converted = CONVERTED_NATIVE_CASTS.remove(event.context);
        if (converted != null && event.context.getUnwrappedCaster() instanceof ServerPlayer player
                && converted.equals(player.getUUID())) event.currentCost = 0;
    }

    @SubscribeEvent public static void tick(ServerTickEvent.Post event) {
        int now = event.getServer().getTickCount();
        REFLECTIONS.entrySet().removeIf(entry -> now - entry.getValue().tick > 3);
        for (Channel channel : snapshot()) {
            if (channel.owner.getServer() != event.getServer()) continue;
            if (!valid(channel) || !spend(channel, channel.manaPerTick)) { stop(channel.owner); continue; }
            channel.ticks++; channelTicks++;
            LivingEntity target = channel.target();
            if (channel.ward()) {
                refreshAdmissions(channel);
                slowFalls(channel, target);
                repelOutsiders(channel, target);
            } else if (channel.ticks % 20 == 0) {
                // Resolve existing EffectHeal and its native stats/events; no onCast/expendMana second payment.
                var selected = selected(channel.owner, channel.hand);
                var resolver = new SpellResolver(SpellContext.fromEntity(selected.spell, channel.owner, selected.stack)).withSilent(true);
                if (resolver.postEvent().isCanceled()) { stop(channel.owner); continue; }
                resolver.onResolveEffect(channel.owner.serverLevel(), new EntityHitResult(target));
                healedPulses++;
            }
            if (channel.ticks % 5 == 0) CapabilityRegistry.getMana(channel.owner).syncToClient(channel.owner);
            if (channel.ticks % 10 == 0) send(channel, true);
        }
    }

    @SubscribeEvent public static void beginTick(ServerTickEvent.Pre event) { projectileChecks = 0; }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void projectileTick(EntityTickEvent.Pre event) {
        if (CHANNELS.isEmpty() || !(event.getEntity() instanceof Projectile projectile) || projectile.level().isClientSide
                || !projectile.isAlive() || !finite(projectile.getDeltaMovement())) return;
        if (++projectileChecks > 256) return;
        if (recentlyReflected(projectile)) return;
        Vec3 from = projectile.position(), to = from.add(projectile.getDeltaMovement());
        Contact contact = firstContact(projectile, from, to);
        if (contact != null) reflect(projectile, contact);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void projectileImpact(ProjectileImpactEvent event) {
        if (CHANNELS.isEmpty()) return;
        Projectile projectile = event.getProjectile();
        if (projectile.level().isClientSide || event.getRayTraceResult().getType() == HitResult.Type.MISS) return;
        // A reflected projectile still collides normally with blocks and entities outside the ward.
        if (recentlyReflected(projectile)) return;
        Vec3 from = projectile.position();
        Contact contact = firstContact(projectile, from, event.getRayTraceResult().getLocation());
        if (contact == null) {
            Vec3 previous = new Vec3(projectile.xo, projectile.yo, projectile.zo);
            contact = firstContact(projectile, previous, event.getRayTraceResult().getLocation());
        }
        if (contact != null && reflect(projectile, contact)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void incoming(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (CHANNELS.isEmpty() || !Float.isFinite(event.getAmount()) || event.getAmount() <= 0) return;
        var source = event.getSource();
        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        boolean melee = direct instanceof LivingEntity && (source.is(DamageTypes.PLAYER_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO));
        boolean projectile = direct instanceof Projectile;
        if (!melee && !projectile) return;
        for (Channel channel : snapshot()) {
            if (!protects(channel, victim)) continue;
            Vec3 center = center(channel.target());
            Vec3 origin = melee ? center(direct) : attacker != null ? center(attacker) : null;
            // Ambiguous sources and attacks already originating inside receive normal native processing.
            if (!finite(origin) || origin.distanceToSqr(center) <= channel.radius * channel.radius) continue;
            Reflection previous = direct == null ? null : REFLECTIONS.get(direct.getUUID());
            if (projectile && recentlyReflected((Projectile) direct) && previous.owner.equals(channel.owner.getUUID())) {
                event.setCanceled(true); return;
            }
            double cost = impactCost(channel, event.getAmount());
            if (!spend(channel, cost)) { stop(channel.owner); continue; }
            event.setCanceled(true);
            if (melee) repelMelee(channel, (LivingEntity) direct, center);
            blockedAttacks++;
            CapabilityRegistry.getMana(channel.owner).syncToClient(channel.owner);
            return;
        }
    }

    private static Contact firstContact(Projectile projectile, Vec3 from, Vec3 to) {
        if (!finite(from) || !finite(to) || from.distanceToSqr(to) < 1.0e-9) return null;
        Contact nearest = null;
        for (Channel channel : snapshot()) {
            if (!channel.ward() || channel.owner.level() != projectile.level() || !valid(channel)) continue;
            Vec3 center = center(channel.target());
            double radius = channel.radius + Math.min(0.35, projectile.getBbWidth() * 0.5);
            Vec3 motion = to.subtract(from), relative = from.subtract(center);
            if (relative.lengthSqr() <= radius * radius) continue;
            double a = motion.lengthSqr(), b = 2 * relative.dot(motion), c = relative.lengthSqr() - radius * radius;
            double discriminant = b * b - 4 * a * c;
            if (discriminant < 0) continue;
            double fraction = (-b - Math.sqrt(discriminant)) / (2 * a);
            if (fraction < 0 || fraction > 1) continue;
            Vec3 point = from.add(motion.scale(fraction));
            Vec3 normal = point.subtract(center).normalize();
            if (motion.dot(normal) >= -1.0e-7) continue;
            HitResult block = channel.owner.serverLevel().clip(new ClipContext(from, point, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, projectile));
            if (block.getType() != HitResult.Type.MISS && from.distanceToSqr(block.getLocation()) + .001 < from.distanceToSqr(point)) continue;
            double distance = from.distanceToSqr(point);
            if (nearest == null || distance < nearest.distance) nearest = new Contact(channel, point, normal, distance);
        }
        return nearest;
    }

    private static boolean reflect(Projectile projectile, Contact contact) {
        Vec3 velocity = projectile.getDeltaMovement();
        if (!finite(velocity)) return false;
        Vec3 reflected = velocity.subtract(contact.normal.scale(2 * velocity.dot(contact.normal)));
        if (!finite(reflected) || reflected.lengthSqr() < 1.0e-9) return false;
        double damage = WardProjectileThreat.damage(projectile);
        if (!Double.isFinite(damage)) return false;
        if (!spend(contact.channel, impactCost(contact.channel, damage))) { stop(contact.channel.owner); return false; }
        // Preserve the projectile type, original owner, resolver and native collision/damage behavior.
        projectile.setPos(contact.point.add(contact.normal.scale(0.08)));
        projectile.setDeltaMovement(reflected);
        projectile.hasImpulse = true; projectile.hurtMarked = true;
        REFLECTIONS.put(projectile.getUUID(), new Reflection(contact.channel.owner.getUUID(), projectile.level().getServer().getTickCount()));
        reflectedProjectiles++;
        CapabilityRegistry.getMana(contact.channel.owner).syncToClient(contact.channel.owner);
        return true;
    }

    private static boolean recentlyReflected(Projectile projectile) {
        Reflection reflection = REFLECTIONS.get(projectile.getUUID());
        return reflection != null && projectile.level().getServer() != null
                && projectile.level().getServer().getTickCount() - reflection.tick <= 3;
    }

    private static double impactCost(Channel channel, double damage) {
        return Math.clamp(Math.max(0, damage) * IMPACT_MANA_PER_DAMAGE.get() * channel.discount, 1, MAX_IMPACT_MANA.get());
    }

    private static void repelMelee(Channel channel, LivingEntity attacker, Vec3 center) {
        Vec3 radial = center(attacker).subtract(center);
        if (!finite(radial) || radial.lengthSqr() < 1.0e-9 || attacker.isPassenger()) return;
        double response = Math.clamp(channel.power / MagicPhysics.nativeWeight(attacker), 0.002, 1.3);
        Vec3 push = radial.normalize().scale(0.25 * response);
        attacker.push(push.x, Math.clamp(push.y, 0, 0.06), push.z);
        attacker.hasImpulse = true; attacker.hurtMarked = true;
    }

    private static void slowFalls(Channel channel, LivingEntity target) {
        Vec3 center = center(target);
        for (LivingEntity player : channel.owner.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(channel.radius))) {
            if (!channel.admitted.contains(player.getUUID()) || !usable(player) || !inside(player, center, channel.radius)
                    || player.isPassenger() || player.isFallFlying()
                    || player instanceof ServerPlayer serverPlayer && serverPlayer.getAbilities().flying) continue;
            Vec3 velocity = player.getDeltaMovement();
            if (finite(velocity) && velocity.y < -0.12) {
                // This bounded drag exceeds vanilla gravity (~0.08/tick), so it converges
                // to a real slow descent instead of only delaying terminal acceleration.
                double step = Math.min(0.18, -0.12 - velocity.y);
                player.setDeltaMovement(velocity.x, velocity.y + step, velocity.z);
                player.hasImpulse = true; player.hurtMarked = true;
                player.fallDistance = Math.max(0, player.fallDistance - (float) (0.15 + step * 3));
            } else if (finite(velocity) && velocity.y >= -0.2) player.fallDistance = 0;
        }
    }

    private static void repelOutsiders(Channel channel, LivingEntity target) {
        Vec3 center = center(target);
        int visited = 0;
        for (LivingEntity outsider : channel.owner.serverLevel().getEntitiesOfClass(LivingEntity.class,
                new AABB(center, center).inflate(channel.radius + 0.6))) {
            if (++visited > 96) break;
            if (!outsider.isAlive() || outsider.isSpectator() || outsider.isPassenger() || channel.admitted.contains(outsider.getUUID())) continue;
            if (outsider instanceof ServerPlayer && !channel.owner.getServer().isPvpAllowed()) continue;
            Vec3 radial = center(outsider).subtract(center);
            double distance = radial.length();
            if (distance < 0.15 || distance > channel.radius + 0.45 || !clearLine(channel.owner.serverLevel(), center, center(outsider), target)) continue;
            Vec3 direction = radial.normalize();
            Vec3 velocity = outsider.getDeltaMovement();
            if (!finite(velocity)) continue;
            double response = Math.clamp(channel.power / MagicPhysics.nativeWeight(outsider), 0.002, 1.3);
            double delta = Math.min(0.15 * response, Math.max(0, (0.25 - velocity.dot(direction)) * 0.35 * response));
            if (delta <= 0) continue;
            outsider.push(direction.x * delta, Math.clamp(direction.y * delta, -0.03, 0.06), direction.z * delta);
            outsider.hasImpulse = true; outsider.hurtMarked = true;
        }
    }

    private static boolean spend(Channel channel, double cost) {
        if (!Double.isFinite(cost) || cost < 0 || !hasManaOrigin(channel.owner)) return false;
        var mana = CapabilityRegistry.getMana(channel.owner);
        if (mana == null || !Double.isFinite(mana.getCurrentMana()) || mana.getCurrentMana() < 0
                || mana.getCurrentMana() + 1.0e-9 < cost) return false;
        if (cost == 0) return channel.discount == 0;
        double before = mana.getCurrentMana();
        mana.removeMana(cost);
        manaDrained += Math.max(0, before - mana.getCurrentMana());
        return true;
    }

    private static boolean valid(Channel channel) {
        if (!ENABLED.get() || !usable(channel.owner) || !hasManaOrigin(channel.owner)
                || !channel.owner.level().dimension().location().equals(channel.dimension)
                || channel.owner.getServer().getTickCount() - channel.keepalive > HEARTBEAT_TIMEOUT) return false;
        Selected now = selected(channel.owner, channel.hand);
        if (now == null || now.slot != channel.slot || now.stack.getItem() != channel.item || !now.ids.equals(channel.ids)) return false;
        LivingEntity target = channel.target();
        return target != null && usable(target) && channel.owner.distanceToSqr(target) <= TARGET_RANGE.get() * TARGET_RANGE.get();
    }

    private static boolean protects(Channel channel, LivingEntity player) {
        refreshAdmissions(channel);
        return channel.ward() && channel.owner.level() == player.level() && valid(channel)
                && channel.admitted.contains(player.getUUID()) && inside(player, center(channel.target()), channel.radius);
    }

    /** Admission is an activation snapshot that can only shrink until the next cast. */
    private static void refreshAdmissions(Channel channel) {
        if (!channel.ward()) return;
        LivingEntity target = channel.target();
        if (target == null) return;
        Vec3 center = center(target);
        double radius = channel.radius + 0.15;
        channel.admitted.removeIf(id -> !id.equals(channel.target)
                && (!(channel.owner.serverLevel().getEntity(id) instanceof LivingEntity player)
                || !usable(player) || player.level() != target.level() || !inside(player, center, radius)));
    }

    private static Selected selected(ServerPlayer player, InteractionHand hand) {
        if (hand == null) return null;
        ItemStack stack = player.getItemInHand(hand);
        if (!SustainedRecipe.isSustainedBook(stack)) return null;
        var caster = SpellCasterRegistry.from(stack);
        Spell spell = caster.getSpell();
        return new Selected(stack, hand, caster.getCurrentSlot(), spell, SustainedRecipe.parse(spell),
                spell.unsafeList().stream().map(part -> part.getRegistryName()).toList());
    }

    private static boolean bookAllows(ServerPlayer owner, Selected selected) {
        if (!(selected.stack.getItem() instanceof SpellBook book)) return false;
        if (owner.isCreative() || book.getTier() == SpellTier.CREATIVE) return selected.spell.unsafeList().stream().allMatch(part -> part.isEnabled());
        var cap = CapabilityRegistry.getPlayerDataCap(owner);
        var starters = GlyphRegistry.getDefaultStartingSpells();
        return cap != null && selected.spell.unsafeList().stream().allMatch(part -> part.isEnabled()
                && part.getConfigTier().value <= book.getTier().value && (cap.knowsGlyph(part) || starters.contains(part)));
    }

    private static LivingEntity initialTarget(ServerPlayer owner, SustainedRecipe.Kind kind) {
        Vec3 start = owner.getEyePosition(), end = start.add(owner.getLookAngle().scale(TARGET_RANGE.get()));
        HitResult block = owner.serverLevel().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        double limit = block.getType() == HitResult.Type.MISS ? start.distanceToSqr(end) : start.distanceToSqr(block.getLocation());
        LivingEntity result = null;
        for (LivingEntity candidate : owner.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1))) {
            if (candidate == owner || !usable(candidate)) continue;
            if (kind == SustainedRecipe.Kind.WIND_WARD && !friendlyAtActivation(owner, candidate)) continue;
            var hit = candidate.getBoundingBox().inflate(candidate.getPickRadius()).clip(start, end);
            if (hit.isEmpty()) continue;
            double distance = start.distanceToSqr(hit.get());
            if (distance < limit) { result = candidate; limit = distance; }
        }
        return result;
    }

    /** Admit teammates and the owner's pets; unteamed players share the original activation snapshot. */
    private static boolean friendlyAtActivation(ServerPlayer owner, LivingEntity ally) {
        return owner == ally || owner.isAlliedTo(ally)
                || ally instanceof OwnableEntity pet && owner.getUUID().equals(pet.getOwnerUUID())
                || ally instanceof ServerPlayer && owner.getTeam() == null;
    }
    private static boolean usable(LivingEntity player) { return player != null && player.isAlive() && !player.isRemoved() && !player.isSpectator(); }
    private static boolean hasManaOrigin(ServerPlayer player) {
        return player.getServer() != null && ManaOrigins.get(player.getServer()).ensure(player.getUUID()).hasMana();
    }
    private static boolean inside(Entity entity, Vec3 center, double radius) { return center(entity).distanceToSqr(center) <= radius * radius; }
    private static Vec3 center(Entity entity) { return entity.getBoundingBox().getCenter(); }
    private static boolean finite(Vec3 point) { return point != null && Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z); }
    private static boolean clearLine(ServerLevel level, Vec3 from, Vec3 to, Entity context) {
        HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context));
        return hit.getType() == HitResult.Type.MISS || from.distanceToSqr(hit.getLocation()) + .01 >= from.distanceToSqr(to);
    }
    private static List<Channel> snapshot() { return CHANNELS.values().stream().sorted(CHANNEL_ORDER).toList(); }

    public static void stop(ServerPlayer owner) {
        Channel channel = CHANNELS.remove(owner.getUUID());
        if (channel == null) { inactive(owner); return; }
        stoppedChannels++;
        var mana = CapabilityRegistry.getMana(owner);
        if (mana != null) mana.syncToClient(owner);
        PacketDistributor.sendToAllPlayers(state(channel, false));
    }
    private static void send(Channel channel, boolean active) { PacketDistributor.sendToAllPlayers(state(channel, active)); }
    private static SustainedStatePayload state(Channel channel, boolean active) {
        LivingEntity target = channel.target();
        Vec3 center = target == null ? channel.lastCenter : center(target);
        channel.lastCenter = center;
        return new SustainedStatePayload(channel.owner.getId(), channel.dimension, channel.target, center.x, center.y, center.z,
                (float) channel.radius, channel.ward(), active);
    }
    private static void inactive(ServerPlayer owner) {
        Vec3 center = center(owner);
        PacketDistributor.sendToPlayer(owner, new SustainedStatePayload(owner.getId(), owner.level().dimension().location(), owner.getUUID(),
                center.x, center.y, center.z, 0, false, false));
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DIMENSION_RELEASE_REQUIRED.remove(player.getUUID());
            stop(player);
        }
    }
    @SubscribeEvent public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            DIMENSION_RELEASE_REQUIRED.add(player.getUUID());
            stop(player);
        }
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) {
        CHANNELS.clear(); REFLECTIONS.clear(); DIMENSION_RELEASE_REQUIRED.clear();
        CONVERTED_NATIVE_CASTS.clear();
    }
    public static boolean isActive(ServerPlayer owner) { return CHANNELS.containsKey(owner.getUUID()); }
    public static boolean isProtected(LivingEntity player) { return snapshot().stream().anyMatch(channel -> protects(channel, player)); }
    public static UUID lockedTarget(ServerPlayer owner) { Channel channel = CHANNELS.get(owner.getUUID()); return channel == null ? null : channel.target; }
    public static Set<UUID> admittedPlayers(ServerPlayer owner) { Channel channel = CHANNELS.get(owner.getUUID()); return channel == null ? Set.of() : Set.copyOf(channel.admitted); }
    public static long channelTicks() { return channelTicks; }
    public static long healPulses() { return healedPulses; }
    public static long reflections() { return reflectedProjectiles; }
    public static long blockedAttacks() { return blockedAttacks; }
    public static long stoppedChannels() { return stoppedChannels; }
    public static double totalManaDrained() { return manaDrained; }
    private record Selected(ItemStack stack, InteractionHand hand, int slot, Spell spell, SustainedRecipe.Selection recipe, List<ResourceLocation> ids) { }
    private record Contact(Channel channel, Vec3 point, Vec3 normal, double distance) { }
    private record Reflection(UUID owner, int tick) { }
    private static final class Channel {
        final ServerPlayer owner;
        final UUID target;
        final InteractionHand hand;
        final Item item;
        final int slot;
        final List<ResourceLocation> ids;
        final ResourceLocation dimension;
        final SustainedRecipe.Kind kind;
        final Set<UUID> admitted = new HashSet<>();
        final double radius, power, manaPerTick, discount;
        int keepalive, ticks;
        Vec3 lastCenter;
        Channel(ServerPlayer owner, LivingEntity target, Selected selected, double radius, double power, double manaPerTick, double discount) {
            this.owner = owner; this.target = target.getUUID(); hand = selected.hand; item = selected.stack.getItem();
            slot = selected.slot; ids = List.copyOf(selected.ids); dimension = owner.level().dimension().location(); kind = selected.recipe.kind();
            this.radius = radius; this.power = power; this.manaPerTick = manaPerTick; this.discount = discount;
            keepalive = owner.getServer().getTickCount(); lastCenter = center(target);
        }
        boolean ward() { return kind == SustainedRecipe.Kind.WIND_WARD; }
        LivingEntity target() { return owner.serverLevel().getEntity(target) instanceof LivingEntity entity ? entity : null; }
    }
    private SustainedController() { }
}
