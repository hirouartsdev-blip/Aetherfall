package dev.arcanum.irons.armedguard;

import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** A physical skill. No mana eligibility, item-use interception, or client-authoritative damage. */
public final class ArmedGuardModule {
    public static final TagKey<DamageType> BLOCKABLE = TagKey.create(Registries.DAMAGE_TYPE, id("armed_guard_blockable"));
    public static final TagKey<Item> WEAPONS = TagKey.create(Registries.ITEM, id("armed_guard_weapons"));
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Method RAGDOLL_CHECK = ragdollCheck();

    public static void register(IEventBus bus) {
        ArmedGuardAttributes.register(bus);
        bus.addListener(ArmedGuardNetwork::register);
        NeoForge.EVENT_BUS.addListener(ArmedGuardModule::tick);
        // Resolve a real physical block before LOWEST melee add-ons create auxiliary damage.
        // Earlier ward/dodge cancellations still retain priority.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, ArmedGuardModule::damage);
        NeoForge.EVENT_BUS.addListener((AttackEntityEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player && isGuarding(player)) event.setCanceled(true);
            interrupt(event.getEntity());
        });
        NeoForge.EVENT_BUS.addListener((SpellPreCastEvent event) -> interrupt(event.getEntity()));
        NeoForge.EVENT_BUS.addListener(ArmedGuardModule::rightClickBlock);
        NeoForge.EVENT_BUS.addListener(ArmedGuardModule::rightClickItem);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> reset(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> resetWithRelease(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> resetWithRelease(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent event) -> reset(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> SESSIONS.clear());
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer recipient && event.getTarget() instanceof ServerPlayer owner)
                ArmedGuardNetwork.send(recipient, payload(owner, session(owner)));
        });
    }

    public static boolean isEligibleWeapon(ItemStack stack) {
        return ArmedGuardWeapons.isEligible(stack);
    }

    public static boolean usesTwoHands(ItemStack stack) {
        return ArmedGuardWeapons.usesTwoHands(stack);
    }

    /** Whether RMB may belong to guard; real item/off-hand abilities keep their existing use action. */
    public static boolean canOwnUse(Player player) {
        if (player == null || dev.arcanum.irons.combatclash.CombatClashModule.isLocked(player)
                || dev.arcanum.irons.combatclash.CombatClashModule.isStaggered(player)
                || dev.arcanum.irons.combatclash.slam.GroundSlamModule.isActive(player)) return false;
        ItemStack main = player.getMainHandItem();
        if (!player.isAlive() || player.isSpectator() || player.isShiftKeyDown() || player.isUsingItem()
            || player.getAttribute(ArmedGuardAttributes.ACCESS) == null || player.getAttributeValue(ArmedGuardAttributes.ACCESS) < .5
            || !player.getOffhandItem().isEmpty() || !isEligibleWeapon(main) || main.getUseAnimation() != UseAnim.NONE) return false;
        try {
            // An overridden item.use may be an ability even when its UseAnim is NONE.
            return main.getItem().getClass().getMethod("use", Level.class, Player.class, InteractionHand.class).getDeclaringClass() == Item.class;
        } catch (ReflectiveOperationException | LinkageError ignored) { return false; }
    }

    public static boolean isGuarding(ServerPlayer player) {
        Session state = SESSIONS.get(player.getUUID());
        return state != null && !state.model.broken() && wantsGuard(player, state);
    }

    private static void rightClickItem(PlayerInteractEvent.RightClickItem event) {
        // Vanilla still attempts Item.use while RMB is held with an inert sword.
        // That harmless attempt must not repeatedly inhibit the guard's input lease.
        if (event.getHand() == InteractionHand.MAIN_HAND && canOwnUse(event.getEntity())) return;
        interrupt(event.getEntity());
    }

    public static boolean canGuardAtBlock(Player player, BlockPos pos) {
        return ArmedGuardInteractions.canGuardAtBlock(player, pos);
    }

    private static void rightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (canOwnUse(event.getEntity()) && canGuardAtBlock(event.getEntity(), event.getPos())) return;
        interrupt(event.getEntity());
    }

    static void held(ServerPlayer player, boolean down) {
        Session state = session(player);
        long now = player.serverLevel().getGameTime();
        if (!down) {
            state.held = false;
            state.requiresRelease = false;
        } else if (!state.requiresRelease && eligible(player) && now >= state.inhibitedUntil) {
            // Renew only the same equipment lease. A changed weapon needs a release/new press.
            if (state.held && !sameEquipment(player, state)) { state.held = false; state.requiresRelease = true; state.inhibitedUntil = now + 10; }
            else {
                if (!state.held) { state.main = player.getMainHandItem().copy(); state.off = player.getOffhandItem().copy(); }
                state.held = true;
                state.leaseUntil = now + 20;
            }
        } else state.held = false;
        sync(player, state, true);
    }

    private static boolean unlocked(ServerPlayer player) { return player.getAttributeValue(ArmedGuardAttributes.ACCESS) >= .5; }
    private static boolean eligible(ServerPlayer player) {
        return !(player instanceof FakePlayer) && player.isAlive() && !player.isSpectator() && !player.isSleeping()
            && canOwnUse(player) && !ragdolled(player) && player.containerMenu == player.inventoryMenu && !player.isUsingItem()
            && !MagicData.getPlayerMagicData(player).isCasting()
            && !ArmedGuardSpellEngineCompat.isBusy(player)
            && isEligibleWeapon(player.getMainHandItem());
    }
    private static boolean sameEquipment(ServerPlayer player, Session state) {
        return ItemStack.isSameItemSameComponents(player.getMainHandItem(), state.main)
            && ItemStack.isSameItemSameComponents(player.getOffhandItem(), state.off);
    }
    private static boolean wantsGuard(ServerPlayer player, Session state) {
        long now = player.serverLevel().getGameTime();
        return state.held && now <= state.leaseUntil && now >= state.inhibitedUntil && eligible(player) && sameEquipment(player, state);
    }

    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        Session state = session(player);
        ResourceLocation dimension = player.level().dimension().location();
        if (!dimension.equals(state.dimension) || state.position.distanceToSqr(player.position()) > 64 || !player.isAlive()) {
            state.held = false;
            state.requiresRelease = true;
            state.inhibitedUntil = player.serverLevel().getGameTime() + 20;
        }
        state.dimension = dimension;
        state.position = player.position();
        if (state.held && !sameEquipment(player, state)) state.requiresRelease = true;
        if (!wantsGuard(player, state)) state.held = false;
        state.model = ArmedGuardModel.tick(state.model, capacity(player), recovery(player), player.serverLevel().getGameTime(), state.held);
        sync(player, state, false);
    }

    private static void damage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isCanceled()
                || !Float.isFinite(event.getAmount()) || event.getAmount() <= 0 || !isGuarding(player)) return;
        var source = event.getSource();
        // No projectiles, spells, explosions, falls or effects over time, even if another datapack adds their type to our tag.
        if (!source.is(BLOCKABLE) || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.IS_PROJECTILE)
            || source.is(DamageTypeTags.IS_EXPLOSION) || !(source.getDirectEntity() instanceof LivingEntity attacker) || attacker == player) return;
        Vec3 direction = attacker.position().subtract(player.position());
        if (!ArmedGuardModel.inFront(player.getYRot(), direction.x, direction.z)) return;
        Session state = session(player);
        state.model = ArmedGuardModel.defend(state.model, event.getAmount(), capacity(player), recovery(player), player.serverLevel().getGameTime());
        event.setCanceled(true);
        // Feedback belongs to a confirmed physical block, including a blocked hammer strike.
        // It does not grant a clash, change weapon eligibility, or cancel any additional damage.
        Vec3 contact = player.getEyePosition().add(direction.multiply(1, 0, 1).normalize()
                .scale(Math.min(.65, direction.horizontalDistance() * .5))).add(0, -.25, 0);
        player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK,
                contact.x, contact.y, contact.z, 6, .035, .035, .035, .035);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ANVIL_HIT, SoundSource.PLAYERS, .70f,
            (state.model.blockSerial() & 1) == 0 ? 1.85f : 1.70f);
        sync(player, state, true);
    }

    private static void interrupt(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) return;
        Session state = SESSIONS.get(player.getUUID());
        if (state == null) return;
        state.held = false;
        state.inhibitedUntil = player.serverLevel().getGameTime() + 10;
        sync(player, state, true);
    }
    private static void reset(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) return;
        Session old = SESSIONS.remove(player.getUUID());
        if (old != null) { old.held = false; old.model = ArmedGuardModel.State.empty(); broadcast(player, payload(player, old)); }
    }
    private static void resetWithRelease(LivingEntity entity) {
        boolean wasHolding = entity instanceof ServerPlayer player
                && SESSIONS.containsKey(player.getUUID()) && SESSIONS.get(player.getUUID()).held;
        reset(entity);
        if (entity instanceof ServerPlayer player) {
            Session state = session(player);
            state.requiresRelease = wasHolding;
            state.inhibitedUntil = player.serverLevel().getGameTime() + 20;
        }
    }
    private static Session session(ServerPlayer player) { return SESSIONS.computeIfAbsent(player.getUUID(), ignored -> new Session(player)); }
    private static float capacity(ServerPlayer player) { return ArmedGuardModel.capacity((float) player.getAttributeValue(ArmedGuardAttributes.CAPACITY)); }
    private static float recovery(ServerPlayer player) { return ArmedGuardModel.recovery((float) player.getAttributeValue(ArmedGuardAttributes.RECOVERY)); }
    private static ArmedGuardStatePayload payload(ServerPlayer player, Session state) {
        return new ArmedGuardStatePayload(player.getUUID(), player.level().dimension().location(), unlocked(player),
            !state.model.broken() && wantsGuard(player, state), state.model.load(), capacity(player), state.model.brokenTicks(), state.model.blockSerial());
    }
    private static void sync(ServerPlayer player, Session state, boolean urgent) {
        long now = player.serverLevel().getGameTime();
        var current = payload(player, state);
        boolean changed = !current.equals(state.lastPayload);
        // A confirmed hit/release must reach observers immediately, even if another
        // snapshot was sent this tick. Only periodic state refreshes are throttled.
        if (!urgent && now - state.lastSent < (changed ? 2 : 10)) return;
        if (urgent && !changed) return;
        broadcast(player, current);
        state.lastSent = now;
        state.lastPayload = current;
    }
    private static void broadcast(ServerPlayer player, ArmedGuardStatePayload payload) {
        ArmedGuardNetwork.send(player, payload);
        for (ServerPlayer recipient : player.serverLevel().getChunkSource().chunkMap.getPlayers(player.chunkPosition(), false))
            if (recipient != player) ArmedGuardNetwork.send(recipient, payload);
    }
    private static Method ragdollCheck() {
        try {
            return Class.forName("dev.leo.sableplayerragdoll.api.RagdollAPI", false,
                    ArmedGuardModule.class.getClassLoader()).getMethod("isRagdolled", ServerPlayer.class);
        } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }
    private static boolean ragdolled(ServerPlayer player) {
        if (RAGDOLL_CHECK == null) return false;
        try { return Boolean.TRUE.equals(RAGDOLL_CHECK.invoke(null, player)); }
        catch (ReflectiveOperationException | LinkageError ignored) { return false; }
    }
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("arcanum", path); }
    private static final class Session {
        ArmedGuardModel.State model = ArmedGuardModel.State.empty();
        boolean held, requiresRelease;
        long leaseUntil, inhibitedUntil, lastSent = Long.MIN_VALUE / 2;
        ItemStack main = ItemStack.EMPTY, off = ItemStack.EMPTY;
        ResourceLocation dimension;
        Vec3 position;
        ArmedGuardStatePayload lastPayload;
        Session(ServerPlayer player) { dimension = player.level().dimension().location(); position = player.position(); }
    }
    private ArmedGuardModule() {}
}
