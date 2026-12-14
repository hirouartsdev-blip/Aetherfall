package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAOE;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentAmplify;
import com.hollingsworth.arsnouveau.common.spell.augment.AugmentExtendTime;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.common.spell.method.MethodTouch;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.TornadoVisuals;
import dev.arcanum.visualbridge.common.spell.EffectHurricane;
import dev.arcanum.visualbridge.physics.SableVortexAdapter;
import dev.arcanum.visualbridge.server.TornadoController;
import dev.arcanum.visualbridge.server.HurricaneMastery;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CameraType;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Isolated integration fixture: a real Ars book is cast with the normal Use key. */
public final class TornadoSmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final String worldName = "arcanum-tornado-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final Map<String, Object> observations = new LinkedHashMap<>();
    private boolean worldRequested, setupRequested, finished, safeDirectory;
    private volatile boolean prepared, useRequested, clientUiReady, captureReady, screenshotPending, screenshotDone, done;
    private Path directory;
    private ServerLevel level;
    private ServerPlayer player;
    private ServerSubLevel deck;
    private Husk target;
    private Husk secondary;
    private Husk escaping;
    private IronGolem heavy;
    private ItemEntity loose;
    private Vec3 heavyStart, looseStart;
    private Vec3 mobStart;
    private Vec3 secondaryStart;
    private volatile int ticks;
    private int castAt = -1, clientUseTicks, stoppedAt = -1, castEvents, resolveEvents;
    private boolean observedField;
    private boolean bodyFieldCast;
    private int primaryId, primaryDuration;
    private double primaryRadius, bodyCastManaPaid;
    private long spawnBefore, livingBefore, looseBefore, releaseBefore, physicsBefore, renderBefore, particlesBefore;
    private double manaBefore, resolveCost, minimumMana, maximumMobHeight, maximumMobTravel;
    private double maximumSecondaryHorizontalTravel;
    private double maximumLooseHeight, maximumHeavyHeight;
    private int confinedTicks, exposedTicks;
    private int topReleaseAt = -1, remainingAtTopRelease;
    private double outwardTravelWhileActive;
    private int escapedTicks;
    private double maximumMainHorizontalTravel, postExpiryHorizontalTravel;
    private Vec3 lastCenter;
    private boolean putBookAway;
    private volatile double maximumBodySpeed, maximumBodyAngularSpeed;
    private double bodyStartHeight;
    private volatile double maximumBodyHeight;
    private boolean sawServerField, cleanupComplete;
    private volatile boolean sawClientField;

    public TornadoSmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::rendered);
        NeoForge.EVENT_BUS.addListener(this::castObserved);
        NeoForge.EVENT_BUS.addListener(this::resolveObserved);
        SableEventPlatform.INSTANCE.onPostPhysicsTick(this::sampleBody);
        LOGGER.info("AVB_TORNADO_SMOKE_START: normal Ars projectile cast, native mob and real Sable body");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Tornado smoke timeout");
            if (!worldRequested && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke"))) throw new IllegalStateException("Unsafe test directory");
                safeDirectory = true;
                if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) { onboarding.onClose(); return; }
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.bobView().set(false);
                mc.options.renderDistance().set(6);
                mc.options.simulationDistance().set(6);
                mc.options.framerateLimit().set(60);
                mc.options.fov().set(80);
                // Shoulder Surfing redirects aimed spells in third person. Cast from a
                // deterministic first-person camera; photograph in third person afterward.
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.toggleModelPart(PlayerModelPart.CAPE, false);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(472019L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (!setupRequested && mc.player != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                observations.put("selectedResourcePacks", mc.getResourcePackRepository().getSelectedIds());
                checkTexture(mc, "ars_nouveau:textures/item/air_essence.png", "Ars Nouveau Refresh 1.2.0.zip");
                checkTexture(mc, "minecraft:textures/gui/sprites/boss_bar/blue_progress.png", "[1.6] Enhanced Boss Bars.zip");
                checkTexture(mc, "minecraft:optifine/cem/player.jem", "-1.21.2 Fresh Moves v3.1 (With Animated Eyes).zip");
                String shader = (String) Class.forName("net.irisshaders.iris.Iris").getMethod("getCurrentPackName").invoke(null);
                boolean compatible = (boolean) Class.forName("dev.djefrey.colorwheel.ClrwlBackend").getMethod("isUsingCompatibleShaderPack").invoke(null);
                observations.put("activeShader", shader); observations.put("colorwheelCompatible", compatible);
                require(shader.equals("BSL_v10.1.1 + Clrwl_1.0.5.zip") && compatible, "Patched BSL shader was not actively compatible with Colorwheel");
                MinecraftServer server = mc.getSingleplayerServer();
                UUID id = mc.player.getUUID();
                server.execute(() -> prepare(server, id));
            }
            if (prepared && mc.player != null && mc.level != null) {
                clientUiReady = mc.screen == null && mc.player.getMainHandItem().getItem() instanceof SpellBook;
                boolean held = useRequested && clientUiReady && clientUseTicks++ < 1;
                mc.options.keyUse.setDown(held);
                if (!held) while (mc.options.keyUse.consumeClick()) { /* Clear manual clicks in this automated fixture only. */ }
                if (TornadoVisuals.activeCount() > 0) sawClientField = true;
                if (sawClientField) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                if (done && screenshotDone) finish(mc);
            }
        } catch (Throwable error) { fail(error.toString()); finish(mc); }
    }

    private void prepare(MinecraftServer server, UUID id) {
        try {
            player = server.getPlayerList().getPlayer(id);
            if (!safeDirectory || player == null) throw new IllegalStateException("Unsafe or missing fixture player");
            level = player.serverLevel();
            dev.arcanum.visualbridge.progression.ManaOrigins.get(server).set(id,
                    new dev.arcanum.visualbridge.progression.ManaOrigin(1000, 0x75B9FF,
                            dev.arcanum.visualbridge.visual.GlyphSemantics.Element.ARCANE, true,
                            dev.arcanum.visualbridge.progression.ManaTier.NORMAL));
            level.setDayTime(6000);
            for (int x = -24; x <= 24; x++) for (int z = -24; z <= 32; z++)
                level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            List<BlockPos> blocks = new ArrayList<>();
            // Separate the rigid-body orbit from the mob orbit. A flying wooden hull
            // hitting a husk is a legitimate escape impulse, not a containment failure.
            for (int x = 18; x <= 20; x++) for (int z = 11; z <= 13; z++) {
                BlockPos position = new BlockPos(x, 85, z);
                level.setBlock(position, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                blocks.add(position);
            }
            deck = SubLevelAssemblyHelper.assembleBlocks(level, blocks.getFirst(), blocks, BoundingBox3i.from(blocks));
            if (deck == null) throw new IllegalStateException("Missing assembled Sable body");
            var center = deck.getMassTracker().getCenterOfMass();
            bodyStartHeight = deck.logicalPose().transformPosition(new Vec3(center.x(), center.y(), center.z())).y;
            target = EntityType.HUSK.create(level);
            if (target == null) throw new IllegalStateException("Missing real husk");
            // NoAI disables native travel in Minecraft. Keep travel active while preventing
            // voluntary walking, so displacement must come from the vortex's real impulses.
            target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            target.setInvulnerable(true); // Fall damage is separate from vortex forces.
            target.setPersistenceRequired();
            target.setPos(1.5, 81, 12.5);
            mobStart = target.position();
            level.addFreshEntity(target);
            secondary = EntityType.HUSK.create(level);
            if (secondary == null) throw new IllegalStateException("Missing second real husk");
            secondary.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            secondary.setInvulnerable(true);
            secondary.setPersistenceRequired();
            secondary.setPos(3.0, 81, 12.5);
            secondaryStart = secondary.position();
            level.addFreshEntity(secondary);
            escaping = EntityType.HUSK.create(level);
            if (escaping == null) throw new IllegalStateException("Missing escape fixture creature");
            escaping.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            escaping.setInvulnerable(true); escaping.setPersistenceRequired();
            escaping.setPos(1.8, 81, 13.4); level.addFreshEntity(escaping);
            heavy = EntityType.IRON_GOLEM.create(level);
            if (heavy == null) throw new IllegalStateException("Missing heavy native creature");
            heavy.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            heavy.setInvulnerable(true); heavy.setPersistenceRequired();
            heavy.setPos(0.1, 81, 12.5); heavyStart = heavy.position(); level.addFreshEntity(heavy);
            loose = new ItemEntity(level, 2.5, 81.15, 12.5, new ItemStack(Items.OAK_PLANKS), 0, 0, 0);
            loose.setNeverPickUp(); looseStart = loose.position(); level.addFreshEntity(loose);
            observations.put("effectiveNativeWeights", Map.of("husk", TornadoController.effectiveWeight(target),
                    "golem", TornadoController.effectiveWeight(heavy), "loosePlank", TornadoController.effectiveWeight(loose)));
            Spell spell = new Spell(MethodProjectile.INSTANCE, EffectHurricane.INSTANCE,
                    AugmentAOE.INSTANCE, AugmentAmplify.INSTANCE, AugmentExtendTime.INSTANCE);
            ItemStack book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.asItem());
            SpellCasterRegistry.from(book).setSpell(spell).saveToStack(book);
            player.setItemInHand(InteractionHand.MAIN_HAND, book);
            player.inventoryMenu.broadcastChanges();
            var mana = CapabilityRegistry.getMana(player);
            if (mana == null) throw new IllegalStateException("Missing Ars mana attachment");
            // This fixture represents an existing archmage-book user. Without preparing its
            // Ars tier, the first recalculation would clamp mana to novice-free capacity 100.
            mana.setBookTier(((SpellBook) book.getItem()).getTier().value);
            mana.setMaxMana(1000);
            mana.setMana(500);
            mana.syncToClient(player);
            manaBefore = mana.getCurrentMana();
            minimumMana = manaBefore;
            resolveCost = new SpellResolver(SpellContext.fromEntity(spell, player, book)).getResolveCost();
            player.setGameMode(GameType.SURVIVAL);
            player.getAbilities().invulnerable = true;
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            Vec3 eye = new Vec3(0.5, 81 + player.getEyeHeight(), -12.5);
            // A real enemy is the aiming target. Ars' lowered projectile spawn still
            // intersects its torso; Hurricane resolves at the actual entity position.
            Vec3 aim = target.position().add(0, 0.9, 0).subtract(eye);
            float yaw = (float) -Math.toDegrees(Math.atan2(aim.x, aim.z));
            float pitch = (float) -Math.toDegrees(Math.atan2(aim.y, Math.hypot(aim.x, aim.z)));
            player.teleportTo(level, eye.x, 81, eye.z, yaw, pitch);
            spawnBefore = TornadoController.spawnedCount();
            livingBefore = TornadoController.livingImpulses();
            looseBefore = TornadoController.looseImpulses();
            releaseBefore = TornadoController.releasedEntities();
            physicsBefore = SableVortexAdapter.applications();
            renderBefore = TornadoVisuals.renderedFrames();
            particlesBefore = TornadoVisuals.emittedParticles();
            prepared = true;
            LOGGER.info("AVB_TORNADO_SMOKE_PREPARED: cost={} pitch={}", resolveCost, pitch);
        } catch (Throwable error) { fail(error.toString()); done = true; screenshotDone = true; prepared = true; }
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || finished || done || player == null || event.getServer() != player.getServer()) return;
        try {
            ticks++;
            if (ticks >= 40 && clientUiReady && !useRequested) {
                // Ars recalculates maximum mana/book tier during ordinary player ticks.
                // Snapshot after that settles, so a pre-cast clamp cannot count as payment.
                manaBefore = CapabilityRegistry.getMana(player).getCurrentMana();
                minimumMana = manaBefore;
                ItemStack stack = player.getItemInHand(InteractionHand.MAIN_HAND);
                resolveCost = new SpellResolver(SpellContext.fromEntity(
                        SpellCasterRegistry.from(stack).getSpell(), player, stack)).getResolveCost();
                require(manaBefore >= resolveCost, "Settled Ars mana cannot afford the fixture spell");
                useRequested = true; castAt = ticks;
            }
            if (castAt >= 0) minimumMana = Math.min(minimumMana, CapabilityRegistry.getMana(player).getCurrentMana());
            if (!putBookAway && resolveEvents > 0 && ticks > castAt + 45) {
                // Keep the normally cast book in the inventory, while preventing a human
                // clicking this test window from launching additional spells during expiry checks.
                observations.put("manaBeforePuttingBookAway", minimumMana);
                player.getInventory().selected = 1; putBookAway = true;
            }
            if (TornadoController.activeCount() > 0) sawServerField = true;
            if (!observedField && !TornadoController.activeFields(level).isEmpty()) {
                observedField = true;
                primaryId = TornadoController.activeFields(level).getFirst().id();
                primaryRadius = TornadoController.lastSpawnRadius();
                primaryDuration = TornadoController.lastSpawnDurationTicks();
                observations.put("fieldCenters", TornadoController.activeFields(level).stream()
                        .map(field -> field.center().toString()).toList());
                observations.put("targetAtFirstField", target.position().toString());
            }
            if (ticks >= 95 && observedField && !bodyFieldCast) {
                // A second, smaller field is resolved by the actual Ars Touch-on-block
                // API, with its own paid mana. Never call TornadoController.spawn directly.
                ItemStack bodyBook = player.getInventory().getItem(0);
                Spell bodySpell = new Spell(MethodTouch.INSTANCE, EffectHurricane.INSTANCE);
                SpellCasterRegistry.from(bodyBook).setSpell(bodySpell);
                var mana = CapabilityRegistry.getMana(player); mana.setMaxMana(1000); mana.setMana(500);
                player.teleportTo(level, 19.5, 81, 9.5, 0, 35);
                var resolver = new SpellResolver(SpellContext.fromEntity(bodySpell, player, bodyBook));
                double expected = resolver.getResolveCost(), before = mana.getCurrentMana();
                boolean resolved = resolver.onCastOnBlock(new BlockHitResult(new Vec3(19.5, 81, 12.5),
                        Direction.UP, new BlockPos(19, 80, 12), false));
                bodyCastManaPaid = before - mana.getCurrentMana();
                require(resolved && bodyCastManaPaid == expected, "Secondary Ars Touch field did not resolve with its exact mana payment");
                observations.put("secondaryArsTouchCost", expected);
                observations.put("secondaryRadius", TornadoController.lastSpawnRadius());
                observations.put("secondaryDuration", TornadoController.lastSpawnDurationTicks());
                player.teleportTo(level, 0.5, 81, -12.5, -2.2F, 1.6F);
                bodyFieldCast = true;
            }
            maximumMobHeight = Math.max(maximumMobHeight, target.getY() - mobStart.y);
            maximumMobTravel = Math.max(maximumMobTravel, target.position().distanceTo(mobStart));
            if (TornadoController.activeCount() > 0) maximumMainHorizontalTravel = Math.max(maximumMainHorizontalTravel,
                    Math.hypot(target.getX() - mobStart.x, target.getZ() - mobStart.z));
            maximumSecondaryHorizontalTravel = Math.max(maximumSecondaryHorizontalTravel,
                    Math.hypot(secondary.getX() - secondaryStart.x, secondary.getZ() - secondaryStart.z));
            maximumLooseHeight = Math.max(maximumLooseHeight, loose.getY() - looseStart.y);
            maximumHeavyHeight = Math.max(maximumHeavyHeight, heavy.getY() - heavyStart.y);
            for (var field : TornadoController.activeFields(level)) {
                if (field.id() != primaryId) continue;
                lastCenter = field.center();
                if (topReleaseAt < 0 && TornadoController.recentlyReleased(field, target.getUUID())) {
                    topReleaseAt = ticks; remainingAtTopRelease = field.remainingTicks();
                }
                if (topReleaseAt >= 0) outwardTravelWhileActive = Math.max(outwardTravelWhileActive,
                        Math.hypot(target.getX() - field.center().x, target.getZ() - field.center().z));
                if (topReleaseAt < 0 && field.remainingTicks() < primaryDuration - 20) {
                    exposedTicks++;
                    double radial = Math.hypot(target.getX() - field.center().x, target.getZ() - field.center().z);
                    if (radial <= field.radius() && target.getY() >= field.center().y - 0.5
                            && target.getY() <= field.center().y + field.height() + 1) confinedTicks++;
                }
                if (ticks == 150) {
                    Vec3 outward = escaping.position().subtract(field.center()).multiply(1, 0, 1).normalize();
                    escaping.push(outward.x * 1.4, 0, outward.z * 1.4); // Outward external impulse; no teleport or velocity overwrite.
                }
                if (ticks > 180 && Math.hypot(escaping.getX() - field.center().x, escaping.getZ() - field.center().z) > field.radius()) escapedTicks++;
            }
            if (stoppedAt >= 0 && lastCenter != null) postExpiryHorizontalTravel = Math.max(postExpiryHorizontalTravel,
                    Math.hypot(target.getX() - lastCenter.x, target.getZ() - lastCenter.z));
            require(finite(target.position()) && finite(target.getDeltaMovement()), "Non-finite native mob movement");
            if (sawServerField && ticks > 100) captureReady = true;
            if (sawServerField && TornadoController.activeCount() == 0 && stoppedAt < 0) stoppedAt = ticks;
            if (castAt >= 0 && !sawServerField && ticks > castAt + 100) throw new IllegalStateException("Normal projectile cast did not create a hurricane");
            if (stoppedAt >= 0 && ticks > stoppedAt + 35) {
                require(TornadoController.spawnedCount() - spawnBefore == 2 && bodyFieldCast,
                        "One native projectile Use and one actual Ars Touch cast must resolve two independent hurricanes");
                require(sawClientField && TornadoVisuals.renderedFrames() > renderBefore, "No synced cloud particles actually rendered");
                require(TornadoVisuals.emittedParticles() > particlesBefore, "No hurricane particles emitted");
                require(TornadoVisuals.activeCount() == 0, "Client funnel did not expire");
                require(TornadoController.livingImpulses() > livingBefore && maximumMobHeight > 1 && maximumMobTravel > 2, "Vortex did not lift and move the mob");
                require(maximumSecondaryHorizontalTravel > 1, "Off-axis mob did not circulate toward the vortex");
                require(maximumMainHorizontalTravel > 0.75, "Mob on the exact axis remained fixed instead of circulating");
                require(escapedTicks > 20, "An external impulse could not free the escape fixture creature");
                require(TornadoController.releasedEntities() > releaseBefore && topReleaseAt > 0
                        && remainingAtTopRelease > 40 && outwardTravelWhileActive > primaryRadius + 2,
                        "Upper orbit was not thrown outward while its hurricane was still active");
                require(maximumLooseHeight > 4 && TornadoController.looseImpulses() > looseBefore, "Loose block item was not lifted");
                require(maximumHeavyHeight < maximumMobHeight * 0.5, "Heavy creature did not resist lift compared to a light creature");
                require(maximumMobHeight > 9 && exposedTicks > 0 && confinedTicks / (double) exposedTicks > 0.75,
                        "Creature was not carried upward and retained inside the field");
                require(SableVortexAdapter.applications() > physicsBefore && maximumBodySpeed > 0.1, "Vortex did not apply real Sable force");
                require(maximumBodyHeight > 2 && SableVortexAdapter.applications() - physicsBefore > 80,
                        "Real Sable blocks were not lifted and retained without a fixture gravity counterforce");
                require(manaBefore - minimumMana >= resolveCost - 10, "Normal Ars cast did not pay its mana cost");
                require(primaryRadius > 4 && primaryDuration > 200, "Ars area/duration modifiers were ignored");
                var mastery = HurricaneMastery.get(player.getServer());
                int xp = mastery.experience(player.getUUID());
                require(xp > 0 && xp <= 8, "Mastery did not credit bounded effective work");
                var restored = HurricaneMastery.load(mastery.save(new net.minecraft.nbt.CompoundTag(), level.registryAccess()), level.registryAccess());
                require(restored.experience(player.getUUID()) == xp, "Mastery did not survive persistence round-trip");
                require(!restored.credit(player, target.getUUID(), player.getServer().overworld().getGameTime()), "Repeated work on the same target bypassed persistent anti-farming");
                observations.put("masteryExperience", xp);
                observations.put("masteryLevel", mastery.level(player.getUUID()));
                observations.put("masteryPersistenceAndRepeatGuard", true);
                ItemStack blockedBook = player.getInventory().getItem(0);
                Spell lockedSpell = new Spell(MethodProjectile.INSTANCE, EffectHurricane.INSTANCE,
                        AugmentAOE.INSTANCE, AugmentAOE.INSTANCE);
                var fixtureMana = CapabilityRegistry.getMana(player);
                fixtureMana.setMaxMana(1000);
                fixtureMana.setMana(500); // Administrative fixture funding, after the ordinary cast ledger is verified.
                double beforeRejectedCast = fixtureMana.getCurrentMana();
                long beforeRejectedSpawn = TornadoController.spawnedCount();
                var lockedResolver = new SpellResolver(SpellContext.fromEntity(lockedSpell, player, blockedBook));
                require(lockedResolver.canCast(player), "Locked recipe fixture failed Ars validation/mana before the mastery hook");
                boolean rejectedCastSucceeded = lockedResolver.onCast(blockedBook, level);
                require(!rejectedCastSucceeded && fixtureMana.getCurrentMana() == beforeRejectedCast
                        && TornadoController.spawnedCount() == beforeRejectedSpawn, "Locked recipe was not refused before mana/casting");
                observations.put("lockedRecipeRefusedWithoutManaDebit", !rejectedCastSucceeded && fixtureMana.getCurrentMana() == beforeRejectedCast);
                cleanup();
                observations.put("normalArsResolveCost", resolveCost);
                observations.put("observedManaDebitWithRegeneration", manaBefore - minimumMana);
                observations.put("spawns", TornadoController.spawnedCount() - spawnBefore);
                observations.put("arsCastEvents", castEvents);
                observations.put("arsHurricaneResolutions", resolveEvents);
                observations.put("radius", primaryRadius);
                observations.put("durationTicks", primaryDuration);
                observations.put("secondaryManaPaid", bodyCastManaPaid);
                observations.put("livingImpulses", TornadoController.livingImpulses() - livingBefore);
                observations.put("maximumMobHeight", maximumMobHeight);
                observations.put("maximumMobTravel", maximumMobTravel);
                observations.put("maximumSecondaryHorizontalTravel", maximumSecondaryHorizontalTravel);
                observations.put("maximumAxisMobHorizontalTravel", maximumMainHorizontalTravel);
                observations.put("escapedTicks", escapedTicks);
                observations.put("postExpiryHorizontalTravel", postExpiryHorizontalTravel);
                observations.put("topReleaseAtTick", topReleaseAt);
                observations.put("hurricaneTicksRemainingAtRelease", remainingAtTopRelease);
                observations.put("outwardTravelWhileHurricaneActive", outwardTravelWhileActive);
                observations.put("releasedEntities", TornadoController.releasedEntities() - releaseBefore);
                observations.put("maximumLooseHeight", maximumLooseHeight);
                observations.put("maximumHeavyHeight", maximumHeavyHeight);
                observations.put("confinedTicks", confinedTicks);
                observations.put("exposedTicks", exposedTicks);
                observations.put("sableApplications", SableVortexAdapter.applications() - physicsBefore);
                observations.put("maximumBodySpeed", maximumBodySpeed);
                observations.put("maximumBodyAngularSpeed", maximumBodyAngularSpeed);
                observations.put("maximumBodyHeightAboveAssembly", maximumBodyHeight);
                observations.put("renderedFrames", TornadoVisuals.renderedFrames() - renderBefore);
                observations.put("particles", TornadoVisuals.emittedParticles() - particlesBefore);
                observations.put("cleanupComplete", cleanupComplete);
                done = true;
            }
        } catch (Throwable error) { fail(error.toString()); cleanup(); done = true; screenshotDone = true; }
    }

    private void castObserved(SpellCastEvent event) {
        if (player == null || event.getEntity() != player || event.getWorld().isClientSide) return;
        castEvents++;
        LOGGER.info("AVB_TORNADO_CAST: tick={} spell={}", ticks, event.spell);
    }

    private void checkTexture(Minecraft mc, String location, String expectedPack) {
        var resource = mc.getResourceManager().getResource(ResourceLocation.parse(location));
        String source = resource.map(value -> value.sourcePackId()).orElse("missing");
        observations.put("resourceSource:" + location, source);
        require(source.endsWith(expectedPack), "Resource priority mismatch: " + location + " came from " + source);
    }

    private void resolveObserved(EffectResolveEvent.Post event) {
        if (player == null || event.shooter != player || event.world.isClientSide
                || event.resolveEffect != EffectHurricane.INSTANCE) return;
        resolveEvents++;
        LOGGER.info("AVB_TORNADO_RESOLVE: tick={} hit={} target={} fields={}", ticks,
                event.rayTraceResult.getLocation(), target.position(), TornadoController.activeCount());
    }

    private void counterGravity(SubLevelPhysicsSystem system, double timeStep) {
        if (finished || deck == null || deck.isRemoved() || deck.getLevel() != system.getLevel() || !(timeStep > 0)) return;
        var handle = RigidBodyHandle.of(deck);
        if (handle == null || !handle.isValid()) return;
        Vector3d impulse = new Vector3d(DimensionPhysicsData.getGravity(system.getLevel()));
        impulse.x = 0; impulse.z = 0;
        impulse.mul(-deck.getMassTracker().getMass() * timeStep);
        handle.applyLinearImpulse(deck.logicalPose().transformNormalInverse(impulse, new Vector3d()));
    }

    private void sampleBody(SubLevelPhysicsSystem system, double timeStep) {
        if (finished || deck == null || deck.isRemoved() || deck.getLevel() != system.getLevel()) return;
        var handle = RigidBodyHandle.of(deck);
        if (handle == null || !handle.isValid()) return;
        Vector3d linear = handle.getLinearVelocity(new Vector3d());
        Vector3d angular = handle.getAngularVelocity(new Vector3d());
        if (!linear.isFinite() || !angular.isFinite()) fail("Non-finite Sable velocity");
        maximumBodySpeed = Math.max(maximumBodySpeed, linear.length());
        maximumBodyAngularSpeed = Math.max(maximumBodyAngularSpeed, angular.length());
        var center = deck.getMassTracker().getCenterOfMass();
        maximumBodyHeight = Math.max(maximumBodyHeight,
                deck.logicalPose().transformPosition(new Vec3(center.x(), center.y(), center.z())).y - bodyStartHeight);
    }

    private void rendered(RenderLevelStageEvent event) {
        if (finished || screenshotPending || screenshotDone || !captureReady || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        screenshotPending = true;
        Minecraft mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, "tornado-native-ars.png", mc.getMainRenderTarget(), message -> {
            if (!Files.isRegularFile(directory.resolve("screenshots/tornado-native-ars.png"))) fail("Missing real screenshot");
            screenshotDone = true;
        });
    }

    private void cleanup() {
        if (deck != null && !deck.isRemoved()) {
            var container = SubLevelContainer.getContainer(level);
            if (container != null) container.removeSubLevel(deck, SubLevelRemovalReason.REMOVED);
        }
        if (target != null) target.discard();
        if (secondary != null) secondary.discard();
        if (escaping != null) escaping.discard();
        if (heavy != null) heavy.discard();
        if (loose != null) loose.discard();
        cleanupComplete = deck == null || deck.isRemoved();
    }
    private void require(boolean condition, String message) { if (!condition) fail(message); }
    private void fail(String message) { if (!failures.contains(message)) failures.add(message); LOGGER.error("AVB_TORNADO_SMOKE_FAIL: {}", message); }
    private static boolean finite(Vec3 vector) { return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z); }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        try {
            if (safeDirectory) {
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("status", done && failures.isEmpty() ? "PASS" : "FAIL");
                report.put("time", Instant.now().toString()); report.put("world", worldName);
                report.put("scope", "Native Use -> Ars Projectile/Hurricane/AOE/Amplify/Extend Time; independent paid Ars Touch/Hurricane field for a real Sable/Rapier body; mana, weights, cloud particles, mastery and lifecycle");
                report.put("fixture", "Sable body uses its real gravity and mass, without fixture support/propulsion or assigned velocity/orientation. The escape creature receives one outward external impulse to test a permeable boundary.");
                report.put("observations", observations); report.put("failures", failures);
                report.put("screenshot", "screenshots/tornado-native-ars.png");
                Files.writeString(directory.resolve("tornado-smoke-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
            }
        } catch (Throwable error) { LOGGER.error("Tornado smoke report failed", error); }
        LOGGER.info("AVB_TORNADO_SMOKE_RESULT: {}", failures.isEmpty() && done ? "PASS" : "FAIL");
        mc.stop();
    }
}
