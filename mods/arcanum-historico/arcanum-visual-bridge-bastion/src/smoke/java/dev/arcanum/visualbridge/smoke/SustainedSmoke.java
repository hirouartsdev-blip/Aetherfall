package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.ManaRegenCalcEvent;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAOE;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHarm;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectHeal;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectIgnite;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.common.spell.method.MethodSelf;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.SustainedInput;
import dev.arcanum.visualbridge.client.SustainedVisuals;
import dev.arcanum.visualbridge.common.spell.EffectWindWard;
import dev.arcanum.visualbridge.progression.ManaOrigin;
import dev.arcanum.visualbridge.progression.ManaOrigins;
import dev.arcanum.visualbridge.progression.ManaTier;
import dev.arcanum.visualbridge.sustained.SustainedController;
import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import io.netty.channel.Channel;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;

/** Real local client Use/C2S/S2C; administrative server bots are explicitly not extra network clients. */
public final class SustainedSmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private enum Phase { SELF_WARD, TOUCH_WARD, SLOW_FALL, HEAL_LOCK, SLOT_STOP, RANGE_STOP, EXHAUST, NO_MANA, DIMENSION_STOP }
    private final String worldName = "arcanum-sustained-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 420_000_000_000L;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final Map<String, Object> observations = new ConcurrentHashMap<>();
    private final List<Entity> fixtures = new ArrayList<>();
    private final Set<Integer> activeActions = new HashSet<>();
    private Path directory;
    private ServerLevel level;
    private ServerPlayer owner;
    private FixturePlayer ally, late, attacker;
    private Cow patient;
    private Arrow arrow;
    private EntityProjectileSpell arsProjectile;
    private volatile boolean worldRequested, setupRequested, prepared, finished, done, ready, wantUse;
    private volatile boolean sawClientActive, captureRequested, screenshotPending, screenshotDone;
    private volatile boolean shaderVerified;
    private volatile int phaseNumber = -1, phaseTicks, renderFrames, clientTicks;
    private volatile float yaw, pitch;
    private Phase phase;
    private int activeTicks, releaseTicks, healResolves, unexpectedlyInactiveTicks;
    private long reflectionBaseline, attacksBaseline, healBaseline;
    private double debitBaseline, manaBaseline, maximumLateSpeed, maximumFallSpeed;
    private double slowfallStartY;
    private double maintenanceBaseline, expectedMaintenancePerTick, measuredMaintenance;
    private float allyHealth, ownerHealth, patientHealth;
    private int maintenanceSamples, slowfallSamples;
    private boolean swordVerified, axeVerified, arrowVerified, arsVerified, releaseRequested;
    private boolean lateVerified, snapshotVerified, environmentVerified, unrelatedAttackVerified;
    private boolean initialAllyRevoked, initialAllyRepelled;
    private double maximumAllyReentrySpeed;
    private int captureCameraFrame = -1;
    private long lastWardRenderCount;
    private long startupAt;

    public SustainedSmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::rendered);
        NeoForge.EVENT_BUS.addListener(this::resolved);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::noFixtureRegen);
        LOGGER.info("AVB_SUSTAINED_SMOKE_START: native mouse use, Ward, paid interceptions, locked Heal and lifecycle");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Sustained smoke timeout");
            if (!worldRequested && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke"))) throw new IllegalStateException("Unsafe test directory");
                if (mc.screen instanceof AccessibilityOnboardingScreen screen) { screen.onClose(); return; }
                mc.options.pauseOnLostFocus = false; mc.options.hideGui = true; mc.options.bobView().set(false);
                mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5); mc.options.framerateLimit().set(60);
                mc.options.fov().set(80); mc.options.setCameraType(CameraType.FIRST_PERSON);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                rules.getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(826421L, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (worldRequested && !setupRequested && mc.player != null && mc.getSingleplayerServer() != null) {
                setupRequested = true; UUID id = mc.player.getUUID();
                mc.getSingleplayerServer().execute(() -> prepare(mc.getSingleplayerServer(), id));
            }
            if (!prepared || mc.player == null || mc.level == null) return;
            clientTicks++;
            if (!ready && mc.screen == null && renderFrames >= 30 && System.nanoTime() - startupAt > 3_000_000_000L) {
                verifyShader(); ready = true;
            }
            mc.player.setYRot(yaw); mc.player.setXRot(pitch);
            // Vanilla Minecraft.handleKeybinds reaches SpellBook.use; no custom beginUse/request(true) call.
            mc.options.keyUse.setDown(wantUse && ready && !done);
            if (SustainedInput.isActive()) sawClientActive = true;
            if (done && !screenshotPending) finish(mc);
        } catch (Throwable error) { fail(error.toString()); finish(mc); }
    }

    private void prepare(MinecraftServer server, UUID id) {
        try {
            owner = server.getPlayerList().getPlayer(id);
            require(owner != null, "Missing real local player");
            level = owner.serverLevel(); level.setDayTime(6000); server.setPvpAllowed(true);
            for (int x = -15; x <= 45; x++) for (int z = -15; z <= 15; z++)
                level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            origin(true); owner.setGameMode(GameType.SURVIVAL);
            owner.getAbilities().flying = false; owner.getAbilities().invulnerable = false; owner.onUpdateAbilities();
            CapabilityRegistry.getMana(owner).setMaxMana(1000); CapabilityRegistry.getMana(owner).setMana(1000);
            var cap = CapabilityRegistry.getPlayerDataCap(owner);
            for (AbstractSpellPart glyph : List.of(MethodSelf.INSTANCE, MethodTouch.INSTANCE, EffectWindWard.INSTANCE,
                    EffectHeal.INSTANCE, AugmentAOE.INSTANCE)) cap.unlockGlyph(glyph);
            CapabilityRegistry.EventHandler.syncPlayerCap(owner);
            CapabilityRegistry.getMana(owner).syncToClient(owner);
            ally = bot("WardInitialAlly", 3.3, 81, .5);
            late = bot("WardLatePlayer", 12, 81, 10);
            attacker = bot("WardAttacker", 7.5, 81, .5);
            patient = EntityType.COW.create(level); require(patient != null, "Missing cow fixture");
            patient.setNoAi(true); patient.setPos(.5, 81, 8.5); patient.setHealth(2); level.addFreshEntity(patient); fixtures.add(patient);
            startupAt = System.nanoTime(); prepared = true;
            LOGGER.info("AVB_SUSTAINED_FIXTURE: isolated world={}, player={}, 3 administrative ServerPlayer bots", worldName, owner.getUUID());
        } catch (Throwable error) { fail(error.toString()); done = true; prepared = true; }
    }

    private FixturePlayer bot(String name, double x, double y, double z) {
        var result = new FixturePlayer(level, new GameProfile(UUID.randomUUID(), name));
        result.setGameMode(GameType.SURVIVAL); result.setPos(x, y, z); result.setHealth(20); result.setNoGravity(true);
        require(result.connection.getConnection().channel() != null, "Administrative transport lacks Netty attributes");
        require(!result.connection.hasChannel(dev.arcanum.visualbridge.network.SustainedStatePayload.TYPE),
                "Administrative bot incorrectly claims negotiated bridge network channel");
        // A profile entry makes the server-side fixture visible to the one real client.
        // This sends no client input and does not turn the bot into a network client.
        owner.connection.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(result)));
        level.addNewPlayer(result); fixtures.add(result);
        ManaOrigins.get(level.getServer()).set(result.getUUID(), new ManaOrigin(1000, 0x75B9FF, Element.ARCANE, false, ManaTier.NORMAL));
        CapabilityRegistry.getMana(result).setMaxMana(1000); CapabilityRegistry.getMana(result).setMana(1000);
        return result;
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || !ready || done || owner == null || owner.getServer() != event.getServer()) return;
        try {
            if (phase == null) { begin(Phase.SELF_WARD); return; }
            phaseTicks++;
            owner.setYRot(yaw); owner.setXRot(pitch);
            if (phaseTicks == 30) wantUse = true;
            if (SustainedController.isActive(owner)) {
                activeTicks++;
                unexpectedlyInactiveTicks = 0;
                if (phase != Phase.NO_MANA) require(SustainedController.lockedTarget(owner) != null, "Active channel missing locked target");
            } else if (activeTicks > 0 && !releaseRequested && phase.ordinal() <= Phase.HEAL_LOCK.ordinal()
                    && ++unexpectedlyInactiveTicks > 20) {
                throw new IllegalStateException(phase + ": channel stopped before its functional checks");
            }
            if (phase == Phase.NO_MANA) {
                if (phaseTicks >= 90) {
                    require(!SustainedController.isActive(owner), "NO_MANA started a sustained channel");
                    observations.put("noManaDenied", true); next();
                }
                return;
            }
            if (activeTicks == 0 && phaseTicks > 110) {
                fail(phase + ": normal Use never started server channel"); next(); return;
            }
            switch (phase) {
                case SELF_WARD -> selfWard();
                case TOUCH_WARD -> touchWard();
                case SLOW_FALL -> slowFall();
                case HEAL_LOCK -> heal();
                case SLOT_STOP -> lifecycle("slot");
                case RANGE_STOP -> lifecycle("range");
                case EXHAUST -> lifecycle("exhaustion");
                case DIMENSION_STOP -> lifecycle("dimension");
                case NO_MANA -> { }
            }
        } catch (Throwable error) { fail(phase + ": " + error); done = true; wantUse = false; cleanup(); }
    }

    private void begin(Phase value) {
        phase = value; phaseNumber = value.ordinal(); phaseTicks = activeTicks = releaseTicks = unexpectedlyInactiveTicks = 0; releaseRequested = false;
        activeActions.clear();
        sawClientActive = false; wantUse = false; yaw = 0; pitch = 0;
        SustainedController.stop(owner);
        origin(true); CapabilityRegistry.getMana(owner).setMaxMana(1000); CapabilityRegistry.getMana(owner).setMana(1000);
        owner.setHealth(20); owner.invulnerableTime = 0; owner.clearFire(); owner.setDeltaMovement(Vec3.ZERO); owner.fallDistance = 0;
        owner.teleportTo(level, .5, 81, .5, 0, 0);
        ally.setPos(3.3, 81, .5); ally.setDeltaMovement(Vec3.ZERO); ally.setHealth(20); ally.invulnerableTime = 0;
            ally.setGameMode(GameType.SURVIVAL); ally.getAbilities().invulnerable = false; ally.onUpdateAbilities();
        late.setPos(12, 81, 10); late.setDeltaMovement(Vec3.ZERO);
        attacker.setPos(7.5, 81, .5); attacker.setDeltaMovement(Vec3.ZERO); attacker.setHealth(20);
        reflectionBaseline = SustainedController.reflections(); attacksBaseline = SustainedController.blockedAttacks();
        debitBaseline = SustainedController.totalManaDrained(); healBaseline = SustainedController.healPulses();
        manaBaseline = CapabilityRegistry.getMana(owner).getCurrentMana(); ownerHealth = owner.getHealth(); allyHealth = ally.getHealth();
        switch (value) {
            case SELF_WARD -> book(MethodSelf.INSTANCE, EffectWindWard.INSTANCE, AugmentAOE.INSTANCE);
            case TOUCH_WARD -> {
                owner.teleportTo(level, 3.6, 81, .5, 0, 0);
                ally.setPos(6, 81, .5); book(MethodTouch.INSTANCE, EffectWindWard.INSTANCE); lookAt(ally);
            }
            case SLOW_FALL -> {
                slowfallStartY = 106; owner.teleportTo(level, .5, slowfallStartY, .5, 0, 0);
                // A temporary platform keeps the native player stationary until the channel starts.
                level.setBlock(new BlockPos(0, 105, 0), Blocks.STONE.defaultBlockState(), 3);
                book(MethodSelf.INSTANCE, EffectWindWard.INSTANCE);
            }
            case HEAL_LOCK, RANGE_STOP -> {
                patient.setPos(.5, 81, 8.5); patient.setDeltaMovement(Vec3.ZERO); patient.setHealth(2);
                patientHealth = patient.getHealth(); book(MethodTouch.INSTANCE, EffectHeal.INSTANCE); lookAt(patient);
            }
            case SLOT_STOP, EXHAUST, DIMENSION_STOP -> book(MethodSelf.INSTANCE, EffectWindWard.INSTANCE);
            case NO_MANA -> { origin(false); CapabilityRegistry.getMana(owner).setMaxMana(0); CapabilityRegistry.getMana(owner).setMana(0); book(MethodSelf.INSTANCE, EffectWindWard.INSTANCE); }
        }
        owner.inventoryMenu.broadcastChanges(); CapabilityRegistry.getMana(owner).syncToClient(owner);
        LOGGER.info("AVB_SUSTAINED_CASE: {}", value);
    }

    private void selfWard() {
        if (atActive(1)) {
            require(SustainedController.admittedPlayers(owner).contains(ally.getUUID()), "Initial ally was not admitted");
            require(!SustainedController.admittedPlayers(owner).contains(late.getUUID()), "Outside player admitted at activation");
            maintenanceBaseline = SustainedController.totalManaDrained();
            Spell current = SpellCasterRegistry.from(owner.getMainHandItem()).getSpell();
            double base = Math.max(1, new Spell(MethodSelf.INSTANCE, EffectWindWard.INSTANCE).getCost());
            double complexity = Math.clamp(current.getCost() / base, .25, 8);
            double discount = Math.clamp(new SpellResolver(SpellContext.fromEntity(current, owner, owner.getMainHandItem()))
                    .getResolveCost() / (double) Math.max(1, current.getCost()), .2, 1);
            expectedMaintenancePerTick = SustainedController.WARD_MANA_PER_SECOND.get() * complexity * discount / 20;
            snapshotVerified = true;
        }
        if (atActive(8)) {
            measuredMaintenance = SustainedController.totalManaDrained() - maintenanceBaseline;
            require(Math.abs(measuredMaintenance - expectedMaintenancePerTick * 7) < .001,
                    "AOE maintenance did not follow actual native recipe complexity/discount");
        }
        if (atActive(20)) {
            attacker.setPos(8.5, 81, .5);
            // In 1.21.1, null means "no firing weapon"; an empty stack is rejected on the server.
            arrow = new Arrow(level, 7.5, 81.9, .5, new ItemStack(Items.ARROW), null);
            arrow.setOwner(attacker); arrow.setBaseDamage(4); arrow.setNoGravity(true); arrow.setDeltaMovement(-.8, 0, 0);
            level.addFreshEntity(arrow); fixtures.add(arrow);
        }
        if (activeTicks > 20 && arrow != null && !arrow.isRemoved() && arrow.getDeltaMovement().x > .05) arrowVerified = true;
        if (atActive(35)) {
            Spell spell = new Spell(MethodProjectile.INSTANCE, EffectHarm.INSTANCE, EffectIgnite.INSTANCE);
            ItemStack book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.asItem());
            attacker.setItemInHand(InteractionHand.MAIN_HAND, book); attacker.setYRot(90); attacker.setXRot(0);
            var resolver = new SpellResolver(SpellContext.fromEntity(spell, attacker, book));
            require(resolver.onCast(book, level), "Actual Ars attacking projectile cast failed");
            arsProjectile = level.getEntitiesOfClass(EntityProjectileSpell.class, new AABB(5, 80, -3, 12, 86, 3),
                    entity -> entity.getOwner() == attacker).stream().findFirst().orElse(null);
            require(arsProjectile != null, "Native Ars cast emitted no tracked projectile"); fixtures.add(arsProjectile);
        }
        if (activeTicks > 35 && arsProjectile != null && !arsProjectile.isRemoved() && arsProjectile.getDeltaMovement().x > .05) arsVerified = true;
        if (atActive(45)) { late.setPos(2.4, 81, .5); late.setDeltaMovement(-.1, 0, 0); }
        if (activeTicks > 45) {
            maximumLateSpeed = Math.max(maximumLateSpeed, late.getDeltaMovement().x);
            lateVerified |= !SustainedController.isProtected(late) && maximumLateSpeed > 0;
        }
        if (atActive(60)) {
            long before = SustainedController.blockedAttacks();
            attacker.setPos(2.1, 81, .5); attacker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            // A real local ServerPlayer is required as the victim for reliable playerAttack events;
            // the attacker is inside this self-centered sphere, so vanilla melee must still hurt.
            owner.invulnerableTime = 0; attacker.attack(owner);
            unrelatedAttackVerified = owner.getHealth() < ownerHealth && before == SustainedController.blockedAttacks();
            require(unrelatedAttackVerified, "Attack from inside was incorrectly made immune");
            owner.invulnerableTime = 0;
            owner.hurt(level.damageSources().inFire(), 1);
            environmentVerified = owner.getHealth() < ownerHealth;
            require(environmentVerified, "Ward canceled unrelated environmental damage");
        }
        if (atActive(66)) { ally.setPos(10.5, 81, .5); ally.setDeltaMovement(Vec3.ZERO); }
        if (atActive(68)) {
            initialAllyRevoked = !SustainedController.admittedPlayers(owner).contains(ally.getUUID())
                    && !SustainedController.isProtected(ally);
            require(initialAllyRevoked, "Initial ally retained admission after leaving the sphere");
            ally.setPos(3.3, 81, .5); ally.setDeltaMovement(-.1, 0, 0);
        }
        if (activeTicks > 68) {
            maximumAllyReentrySpeed = Math.max(maximumAllyReentrySpeed, ally.getDeltaMovement().x);
            initialAllyRepelled |= maximumAllyReentrySpeed > 0 && !SustainedController.isProtected(ally)
                    && !SustainedController.admittedPlayers(owner).contains(ally.getUUID());
        }
        if (atActive(70)) captureRequested = true;
        if (activeTicks >= 95 && !releaseRequested) {
            require(arrowVerified && arsVerified && SustainedController.reflections() - reflectionBaseline >= 2,
                    "Native arrow/Ars projectile reflection velocities were not observed");
            require(snapshotVerified && lateVerified, "Activation admission or late-player repulsion failed");
            require(initialAllyRevoked && initialAllyRepelled, "Initial ally was readmitted on reentry instead of repelled");
            double debit = SustainedController.totalManaDrained() - debitBaseline;
            require(debit >= activeTicks * expectedMaintenancePerTick + 3.9,
                    "Maintenance and four paid native impacts were not actually charged");
            require(sawClientActive, "Real local client never received active Ward S2C");
            observations.put("nativeSelfWard", Map.of("arrow", arrowVerified,
                    "arsProjectile", arsVerified, "newReflections", SustainedController.reflections() - reflectionBaseline,
                    "manaDebited", debit, "latePlayerMaximumOutwardSpeed", maximumLateSpeed,
                    "insideMeleeRemainsNative", unrelatedAttackVerified, "environmentDamageRemainsNative", environmentVerified));
            observations.put("leaveAndReentry", Map.of("admissionRevoked", initialAllyRevoked,
                    "repelledWithoutReadmission", initialAllyRepelled, "maximumOutwardVelocity", maximumAllyReentrySpeed));
            Spell base = new Spell(MethodSelf.INSTANCE, EffectWindWard.INSTANCE);
            Spell enhanced = new Spell(MethodSelf.INSTANCE, EffectWindWard.INSTANCE, AugmentAOE.INSTANCE);
            observations.put("nativeMaintenanceComplexity", Map.of("baseRecipeCost", base.getCost(),
                    "aoeRecipeCost", enhanced.getCost(), "aoeMaintenanceFactor", Math.clamp(enhanced.getCost() / (double) Math.max(1, base.getCost()), .25, 8),
                    "expectedManaPerTick", expectedMaintenancePerTick, "measuredSevenTickMana", measuredMaintenance));
            releaseRequested = true; wantUse = false;
        }
        waitForRelease();
    }

    private void touchWard() {
        if (atActive(8)) {
            // Hit the real local ServerPlayer just outside a Touch sphere's edge. This tests
            // the incoming-damage event without treating a FakePlayer as a network client.
            attacker.setPos(2.8, 81, .5); attacker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            long before = SustainedController.blockedAttacks(); float health = owner.getHealth(); owner.invulnerableTime = 0;
            attacker.attack(owner);
            boolean swingBlocked = owner.getHealth() == health && SustainedController.blockedAttacks() > before;
            boolean eventBlocked = swingBlocked;
            if (!eventBlocked) {
                owner.invulnerableTime = 0;
                eventBlocked = !owner.hurt(level.damageSources().playerAttack(attacker), 4.0F)
                        && owner.getHealth() == health && SustainedController.blockedAttacks() > before;
            }
            swordVerified = eventBlocked;
            require(swordVerified, "Outside sword/playerAttack on real channel owner was not intercepted: health="
                    + health + "->" + owner.getHealth() + ", blocked=" + before + "->" + SustainedController.blockedAttacks()
                    + ", admitted=" + SustainedController.admittedPlayers(owner).contains(owner.getUUID())
                    + ", protected=" + SustainedController.isProtected(owner) + ", distance=" + attacker.distanceTo(owner)
                    + ", swingBlocked=" + swingBlocked);
            observations.put("nativeSwordPlayerAttack", Map.of("swingCancelledByServer", swingBlocked,
                    "incomingDamageOnRealPlayerCancelled", eventBlocked));

            long axeBefore = SustainedController.blockedAttacks(); owner.invulnerableTime = 0;
            attacker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE)); attacker.attack(owner);
            axeVerified = owner.getHealth() == health && SustainedController.blockedAttacks() > axeBefore;
            if (!axeVerified) {
                owner.invulnerableTime = 0;
                axeVerified = !owner.hurt(level.damageSources().playerAttack(attacker), 7.0F)
                        && owner.getHealth() == health && SustainedController.blockedAttacks() > axeBefore;
            }
            require(axeVerified, "Outside axe/playerAttack on real channel owner was not intercepted");
            observations.put("nativeAxePlayerAttack", axeVerified);
        }
        if (atActive(10)) {
            require(ally.getUUID().equals(SustainedController.lockedTarget(owner)), "Touch Ward did not lock server player target");
            yaw = 180; pitch = 0;
        }
        if (activeTicks >= 45 && !releaseRequested) {
            require(ally.getUUID().equals(SustainedController.lockedTarget(owner)) && SustainedController.isProtected(ally),
                    "Touch Ward lost its locked player after looking away");
            require(sawClientActive, "Touch Ward S2C missing");
            observations.put("touchWardPlayerLockAfterLookingAway", true);
            observations.put("nativeTouchWardMelee", Map.of("sword", swordVerified, "axe", axeVerified,
                    "outsideAttackerBlocked", swordVerified && axeVerified));
            releaseRequested = true; wantUse = false;
        }
        waitForRelease();
    }

    private void slowFall() {
        if (atActive(5)) level.setBlock(new BlockPos(0, 105, 0), Blocks.AIR.defaultBlockState(), 3);
        if (activeTicks >= 45 && activeTicks <= 80 && !owner.onGround()) {
            maximumFallSpeed = Math.max(maximumFallSpeed, -owner.getDeltaMovement().y); slowfallSamples++;
        }
        if (activeTicks >= 85 && !releaseRequested) {
            require(slowfallSamples >= 20, "No long native falling window was sampled");
            require(maximumFallSpeed < .38 && owner.getY() < slowfallStartY - 1 && owner.getY() > 85,
                    "Wind Ward did not produce an actual slow descent after 40+ ticks");
            observations.put("slowFall", Map.of("samplesAfter40Ticks", slowfallSamples, "maximumDownwardVelocity", maximumFallSpeed,
                    "startY", slowfallStartY, "endY", owner.getY(), "fallDistance", owner.fallDistance));
            releaseRequested = true; wantUse = false;
        }
        waitForRelease();
    }

    private void heal() {
        if (atActive(10)) { require(patient.getUUID().equals(SustainedController.lockedTarget(owner)), "Heal target not locked"); yaw = 180; }
        if (activeTicks >= 65 && !releaseRequested) {
            require(patient.getHealth() > patientHealth && patient.getUUID().equals(SustainedController.lockedTarget(owner)),
                    "Original Ars Heal failed on fixed target after owner looked away");
            require(healResolves >= 2 && SustainedController.healPulses() - healBaseline >= 2, "Native EffectHeal resolve events missing");
            double debit = SustainedController.totalManaDrained() - debitBaseline;
            require(debit > 10 && debit < 30, "Heal had missing or duplicate native mana payments");
            observations.put("touchHealLock", Map.of("healthBefore", patientHealth, "healthAfter", patient.getHealth(),
                    "nativeResolveEvents", healResolves, "manaDebited", debit, "fixedUuid", patient.getUUID().toString()));
            releaseRequested = true; wantUse = false;
        }
        waitForRelease();
    }

    private void lifecycle(String name) {
        require(releaseTicks == 0 || !SustainedController.isActive(owner), name + " restarted while Use remained held");
        if (atActive(15)) {
            switch (phase) {
                case SLOT_STOP -> {
                    ItemStack stack = owner.getMainHandItem(); var caster = SpellCasterRegistry.from(stack);
                    caster.setCurrentSlot(1).saveToStack(stack); owner.inventoryMenu.broadcastChanges();
                }
                case RANGE_STOP -> patient.setPos(.5, 81, 41.5);
                case EXHAUST -> { CapabilityRegistry.getMana(owner).setMana(.001); CapabilityRegistry.getMana(owner).syncToClient(owner); }
                case DIMENSION_STOP -> {
                    var other = level.getServer().getLevel(Level.NETHER); require(other != null, "Isolated Nether dimension unavailable");
                    other.setBlock(new BlockPos(0, 80, 0), Blocks.STONE.defaultBlockState(), 3);
                    owner.setDeltaMovement(Vec3.ZERO); owner.teleportTo(other, .5, 81, .5, 0, 0);
                }
                default -> { }
            }
        }
        if (activeTicks >= 15 && !SustainedController.isActive(owner)) {
            releaseTicks++;
            // Keep the Use key down after denial: recovery must not automatically start a fresh session.
            if (phase == Phase.EXHAUST && releaseTicks == 10) { CapabilityRegistry.getMana(owner).setMana(100); CapabilityRegistry.getMana(owner).syncToClient(owner); }
            if (releaseTicks >= 30) {
                require(!SustainedController.isActive(owner), name + " channel restarted while Use stayed held");
                observations.put("stopsOn_" + name, true); next();
            }
        } else if (phaseTicks > 160) { fail(name + " did not stop promptly"); next(); }
    }

    private void waitForRelease() {
        if (!releaseRequested) return;
        if (!SustainedController.isActive(owner)) {
            if (++releaseTicks >= 15) { observations.put("releaseStops_" + phase, true); next(); }
        } else if (phaseTicks > 220) { fail(phase + ": release did not stop native channel"); next(); }
    }

    private void next() {
        wantUse = false; SustainedController.stop(owner);
        if (phase == Phase.DIMENSION_STOP) {
            done = true; cleanup(); return;
        }
        begin(Phase.values()[phase.ordinal() + 1]);
    }

    private boolean atActive(int tick) { return activeTicks >= tick && activeActions.add(tick); }

    private void book(AbstractSpellPart... recipe) {
        ItemStack stack = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.asItem());
        SpellCasterRegistry.from(stack).setSpell(new Spell(recipe)).saveToStack(stack);
        owner.setItemInHand(InteractionHand.MAIN_HAND, stack); owner.inventoryMenu.broadcastChanges();
    }
    private void origin(boolean hasMana) {
        ManaOrigins.get(owner.getServer()).set(owner.getUUID(), new ManaOrigin(hasMana ? 1000 : 0, 0x75B9FF, Element.WIND,
                false, hasMana ? ManaTier.NORMAL : ManaTier.NO_MANA));
    }
    private void lookAt(Entity entity) {
        Vec3 offset = entity.getBoundingBox().getCenter().subtract(owner.getEyePosition());
        yaw = (float) Math.toDegrees(Math.atan2(-offset.x, offset.z));
        pitch = (float) -Math.toDegrees(Math.atan2(offset.y, Math.sqrt(offset.x * offset.x + offset.z * offset.z)));
        owner.setYRot(yaw); owner.setXRot(pitch);
    }
    private void resolved(EffectResolveEvent.Post event) {
        if (phase == Phase.HEAL_LOCK && event.shooter == owner && event.resolveEffect == EffectHeal.INSTANCE) healResolves++;
    }
    private void noFixtureRegen(ManaRegenCalcEvent event) {
        // Explicit test-only fixture prevents unrelated Ars regeneration masking maintenance/exhaustion.
        if (event.getEntity() == owner && directory != null && directory.endsWith(Path.of("runs", "visual-smoke"))) event.setRegen(0);
    }
    private void rendered(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || finished) return;
        renderFrames++;
        long renderCalls = SustainedVisuals.renderCalls();
        boolean renderedThisFrame = renderCalls > lastWardRenderCount;
        long callsThisFrame = renderCalls - lastWardRenderCount;
        lastWardRenderCount = renderCalls;
        if (!captureRequested || screenshotPending || screenshotDone || !SustainedInput.isActive()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || !renderedThisFrame) return;
        mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        // Capture after the camera has had a real frame to update.
        if (captureCameraFrame < 0) { captureCameraFrame = renderFrames; return; }
        if (renderFrames <= captureCameraFrame + 1) return;
        try { verifyShader(); }
        catch (Throwable error) { fail("Ward capture shader verification: " + error); done = true; wantUse = false; return; }
        observations.put("wardScreenshotRendering", Map.of("renderFrame", renderFrames, "wardRenderCalls", renderCalls,
                "wardCallsThisFrame", callsThisFrame, "camera", "THIRD_PERSON_FRONT", "activeStateReceived", true));
        screenshotPending = true;
        Screenshot.grab(mc.gameDirectory, "sustained-wind-ward.png", mc.getMainRenderTarget(), message -> {
            if (!Files.isRegularFile(directory.resolve("screenshots/sustained-wind-ward.png"))) fail("Missing actual Ward screenshot");
            screenshotDone = true; screenshotPending = false; captureRequested = false;
            mc.execute(() -> mc.options.setCameraType(CameraType.FIRST_PERSON));
        });
    }
    private void cleanup() {
        if (owner != null) SustainedController.stop(owner);
        for (Entity fixture : fixtures) {
            if (fixture instanceof FixturePlayer player) {
                if (owner != null) owner.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(player.getUUID())));
                player.closeTransport();
            }
            if (fixture != null && !fixture.isRemoved()) fixture.discard();
        }
    }

    private void verifyShader() throws ReflectiveOperationException {
        Class<?> iris = Class.forName("net.irisshaders.iris.Iris");
        String name = (String) iris.getMethod("getCurrentPackName").invoke(null);
        boolean active = ((java.util.Optional<?>) iris.getMethod("getCurrentPack").invoke(null)).isPresent();
        boolean fallback = (boolean) iris.getMethod("isFallback").invoke(null);
        var error = (java.util.Optional<?>) iris.getMethod("getStoredError").invoke(null);
        boolean compatible = (boolean) Class.forName("dev.djefrey.colorwheel.ClrwlBackend")
                .getMethod("isUsingCompatibleShaderPack").invoke(null);
        observations.put("shaderPipeline", Map.of("activeShader", name, "shaderActive", active,
                "shaderFallback", fallback, "shaderError", error.map(Object::toString).orElse("none"),
                "colorwheelCompatible", compatible));
        require(active && !fallback && error.isEmpty() && compatible
                        && "BSL_v10.1.1 + Clrwl_1.0.5.zip".equals(name),
                "Sustained smoke requires the actually active patched BSL/Colorwheel pipeline");
        shaderVerified = true;
    }
    private void require(boolean test, String message) { if (!test) throw new IllegalStateException(message); }
    private void fail(String reason) { failures.add(reason); LOGGER.error("AVB_SUSTAINED_SMOKE_FAIL: {}", reason); }
    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true; mc.options.keyUse.setDown(false);
        try {
            if (directory != null && directory.endsWith(Path.of("runs", "visual-smoke"))) {
                if (!screenshotDone) failures.add("Ward visual screenshot missing");
                if (!shaderVerified) failures.add("Patched BSL/Colorwheel pipeline was not verified");
                var report = new LinkedHashMap<String, Object>();
                report.put("status", done && failures.isEmpty() ? "PASS" : "FAIL"); report.put("time", Instant.now().toString());
                report.put("world", worldName); report.put("observations", observations); report.put("failures", failures);
                report.put("fixture", "One actual integrated-server network client uses normal spellbook mouse Use. Three administrative FakePlayer subclasses test native ServerPlayer admission/attacks; inert EmbeddedChannel transports expose Netty attributes, negotiate no payloads and discard sends. They are not multiplayer clients. Native player profile packets make fixtures visible only to the real client. Patient is a real cow; projectile uses original Ars resolver.onCast. Mana regeneration disabled only for test owner. Slow fall removes a temporary test platform and observes native player descent.");
                report.put("limits", "Native reflection retains projectile owner/resolver. Final random/enchantment damage is bounded conservatively before interception; melee charges actual incoming amount. Does not certify every mod projectile, remote multiplayer clients, or visual shader quality without reviewing screenshot.");
                report.put("screenshot", "screenshots/sustained-wind-ward.png");
                Files.writeString(directory.resolve("sustained-smoke-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
            }
        } catch (Throwable error) { LOGGER.error("Sustained smoke report failed", error); }
        LOGGER.info("AVB_SUSTAINED_SMOKE_RESULT: {}", done && failures.isEmpty() ? "PASS" : "FAIL");
        mc.stop();
    }

    /** Native ServerPlayer attack/hurt methods, with an inert test transport and no artificial protection. */
    private static final class FixturePlayer extends FakePlayer {
        private final FixtureConnection transport;
        FixturePlayer(ServerLevel level, GameProfile profile) {
            super(level, profile);
            transport = new FixtureConnection();
            connection = new FixturePacketListener(level.getServer(), this, transport);
        }
        void closeTransport() { transport.attributes.finishAndReleaseAll(); }
        @Override public boolean isInvulnerableTo(DamageSource source) { return getAbilities().invulnerable; }
        @Override public boolean canHarmPlayer(Player target) { return getServer() != null && getServer().isPvpAllowed(); }
    }

    /** NeoForge optional-payload probes need Channel.attr even for an administrative FakePlayer. */
    private static final class FixtureConnection extends Connection {
        private final EmbeddedChannel attributes = new EmbeddedChannel();
        FixtureConnection() {
            super(PacketFlow.SERVERBOUND);
            ChannelAttributes.setConnectionType(this, ConnectionType.OTHER);
        }
        @Override public Channel channel() { return attributes; }
        @Override public boolean isConnected() { return false; }
        @Override public boolean isConnecting() { return false; }
        @Override public void send(Packet<?> packet) { }
        @Override public void send(Packet<?> packet, PacketSendListener listener) { }
        @Override public void send(Packet<?> packet, PacketSendListener listener, boolean flush) { }
    }

    private static final class FixturePacketListener extends ServerGamePacketListenerImpl {
        private final FixtureConnection transport;
        FixturePacketListener(MinecraftServer server, ServerPlayer player, FixtureConnection transport) {
            super(server, transport, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
            this.transport = transport;
            connectionType = ConnectionType.OTHER;
        }
        @Override public Connection getConnection() { return transport; }
        @Override public void tick() { }
        @Override public void send(Packet<?> packet) { }
        @Override public void send(Packet<?> packet, PacketSendListener listener) { }
        @Override public void disconnect(Component reason) { }
        @Override public void disconnect(DisconnectionDetails details) { }
        @Override public void onDisconnect(DisconnectionDetails details) { }
    }
}
