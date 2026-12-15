package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.perk.PerkAttributes;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.api.util.ManaUtil;
import com.hollingsworth.arsnouveau.common.event.ManaCapEvents;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectIgnite;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.logging.LogUtils;
import daripher.skilltree.capability.skill.PlayerSkills;
import daripher.skilltree.capability.skill.PlayerSkillsProvider;
import daripher.skilltree.client.screen.SkillTreeScreen;
import daripher.skilltree.data.reloader.SkillsReloader;
import daripher.skilltree.data.reloader.SkillTreesReloader;
import daripher.skilltree.exp.ExpHelper;
import daripher.skilltree.network.message.GainSkillPointMessage;
import daripher.skilltree.network.message.LearnSkillMessage;
import dev.arcanum.visualbridge.client.ManaSpiritVisuals;
import dev.arcanum.visualbridge.network.SpiritActionPayload;
import dev.arcanum.visualbridge.network.DebugActionPayload;
import dev.arcanum.visualbridge.common.BridgeItems;
import dev.arcanum.visualbridge.client.DebugScreen;
import dev.arcanum.visualbridge.progression.*;
import dev.arcanum.visualbridge.visual.GlyphSemantics.Element;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

/** Administrative fixtures in a new isolated world; native packets and native death/respawn. */
public final class ProgressionSmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String NS = "arcanum_visual_bridge";
    private final String worldName = "arcanum-progression-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 360_000_000_000L;
    private final List<String> failures = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Map<String, Object> observations = new LinkedHashMap<>();
    private final Set<Integer> actions = new HashSet<>();
    private Path directory;
    private UUID id;
    private ServerPlayer player, beforeDeath;
    private ManaOrigin identity;
    private volatile boolean requested, prepared, finished, done, uiReady;
    private volatile int ticks;
    private int uiTicks, learnedBeforeDeath, pointsBeforeDeath;
    private int baselineMax, baselineCost, trainedMax, trainedCost;
    private double baselineRegen, trainedRegen;
    private long baselineRendered;
    private long xpBefore;
    private int screenshots, pending;
    private boolean openedTree, treeClosed;
    private int pointsBeforeZero;
    private boolean debugOpened;

    public ProgressionSmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        LOGGER.info("AVB_PROGRESSION_SMOKE_START: native Ars mana, PST points/packets, spirit and real death");
    }
    private static ResourceLocation location(String path) { return ResourceLocation.fromNamespaceAndPath(NS, path); }
    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Progression runtime timeout");
            if (!requested && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke"))) throw new IllegalStateException("Unsafe test directory");
                if (mc.screen instanceof AccessibilityOnboardingScreen screen) { screen.onClose(); return; }
                mc.options.pauseOnLostFocus = false; mc.options.hideGui = false;
                mc.options.renderDistance().set(5); mc.options.simulationDistance().set(5); mc.options.framerateLimit().set(60);
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                requested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(523847L, false, false), r -> r.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (requested && !prepared && id == null && mc.player != null && mc.getSingleplayerServer() != null) {
                id = mc.player.getUUID(); mc.getSingleplayerServer().execute(() -> prepare(mc.getSingleplayerServer()));
            }
            if (!prepared || mc.player == null || mc.level == null) return;
            mc.player.setXRot(0); // Keep isolated capture framing independent of cursor movement during startup.
            if (done && !failures.isEmpty()) { finish(mc); return; }
            if (mc.screen == null) uiReady = true;
            if (mc.screen instanceof DeathScreen) { mc.player.respawn(); mc.setScreen(null); }
            if (once(10)) PacketDistributor.sendToServer(new GainSkillPointMessage());
            if (once(20)) learn("core_mana_5"); // Forged disconnected choice must not consume its point.
            if (once(30)) learn("core_root");
            if (once(40)) learn("core_mana_1"); // No points: denied by the server.
            if (once(55)) learn("schools_root");
            if (once(65)) learn("core_mana_1");
            if (once(75)) learn("core_regeneration_1");
            if (once(85)) learn("core_efficiency_1");
            if (once(95)) learn("wind_control_root");
            if (once(105)) learn("core_wind_power_1");
            if (once(115)) learn("core_wind_duration_1");
            if (once(125)) learn("school_fire_root");
            if (once(135)) learn("school_fire_1");
            if (once(145)) learn("school_fire_1"); // Duplicate learning must neither charge nor stack.
            if (once(148)) { mc.options.hideGui = true; mc.gui.getChat().clearMessages(false); }
            if (once(150)) photograph(mc, "mana-spirit-normal.png");
            if (once(152)) PacketDistributor.sendToServer(new SpiritActionPayload((byte) 0));
            if (once(158)) PacketDistributor.sendToServer(new SpiritActionPayload((byte) 1));
            if (once(180)) photograph(mc, "mana-spirit-reveal.png");
            if (once(225)) photograph(mc, "mana-spirit-owner-facing.png");
            if (once(235)) mc.options.hideGui = false;
            if (once(375)) learn("schools_root"); // Even creative mode must obey permanent mana absence.
            if (once(385)) learn("core_root"); // Physical root remains available to a mana-less player.
            if (once(395)) learn("core_mana_1");
            if (once(405)) learn("core_vitality_1");
            if (once(455)) mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
            if (once(470)) PacketDistributor.sendToServer(new DebugActionPayload((byte)0, Element.ICE.ordinal()));
            if (once(490)) PacketDistributor.sendToServer(new DebugActionPayload((byte)1, 3));
            if (once(510)) PacketDistributor.sendToServer(new DebugActionPayload((byte)2, 50_000));
            if (once(530)) PacketDistributor.sendToServer(new DebugActionPayload((byte)3, 0));
            if (once(550)) PacketDistributor.sendToServer(new DebugActionPayload((byte)4, 0));
            if (once(561)) verifyDebugControls(mc, "affinity");
            if (once(563) && mc.screen instanceof DebugScreen screen) {
                var tab = screen.children().stream().filter(child -> child instanceof net.minecraft.client.gui.components.Button)
                        .map(child -> (net.minecraft.client.gui.components.Button) child)
                        .filter(button -> button.getMessage().getString().equals("Mana e espírito")).findFirst();
                require(tab.isPresent(), "Debug native mana tab missing");
                tab.ifPresent(net.minecraft.client.gui.components.Button::onPress);
            }
            if (once(565)) { verifyDebugControls(mc, "mana"); photograph(mc, "arcanum-debug-mana-panel.png"); }
            if (once(566) && mc.screen instanceof DebugScreen screen) screen.children().stream()
                    .filter(child -> child instanceof net.minecraft.client.gui.components.Button)
                    .map(child -> (net.minecraft.client.gui.components.Button) child)
                    .filter(button -> button.getMessage().getString().equals("Afinidade e cor"))
                    .findFirst().ifPresent(net.minecraft.client.gui.components.Button::onPress);
            if (once(568)) photograph(mc, "arcanum-debug-panel.png");
            if (once(570)) mc.setScreen(null);
            if (once(580)) photograph(mc, "mana-spirit-debug-green.png");
            if (once(590)) PacketDistributor.sendToServer(new DebugActionPayload((byte)2, 0));
            if (ticks >= 330 && !openedTree && mc.screen == null) {
                mc.setScreen(new SkillTreeScreen(location("arcanum_core"))); openedTree = true;
            }
            if (openedTree && !treeClosed && ++uiTicks == 15) photograph(mc, "arcanum-native-talents.png");
            if (openedTree && !treeClosed && uiTicks >= 35) { mc.setScreen(null); treeClosed = true; }
            if (done && pending == 0 && treeClosed) finish(mc);
        } catch (Throwable error) { fail(error.toString()); finish(mc); }
    }
    private boolean once(int at) { return uiReady && ticks >= at && actions.add(at); }
    private void learn(String name) {
        var skill = SkillsReloader.getSkillById(location(name));
        if (skill == null) throw new IllegalStateException("Missing synchronized native skill " + name);
        PacketDistributor.sendToServer(new LearnSkillMessage(skill));
    }
    private void prepare(MinecraftServer server) {
        try {
            player = server.getPlayerList().getPlayer(id);
            if (player == null) throw new IllegalStateException("Missing actual fixture player");
            var level = player.serverLevel(); level.setDayTime(6000);
            for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            player.teleportTo(level, 0.5, 81, 0.5, 0, 0);
            player.setRespawnPosition(level.dimension(), new BlockPos(0, 81, 0), 0, true, false);
            identity = new ManaOrigin(120, 0xFF85CC, Element.FIRE, true, ManaTier.NORMAL);
            var data = ManaOrigins.get(server); data.set(id, identity);
            UUID other = UUID.randomUUID(); var second = data.ensure(other);
            require(second.equals(data.ensure(other)), "Another UUID's birth identity rerolled");
            var restored = ManaOrigins.load(data.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            require(identity.equals(restored.ensure(id)) && second.equals(restored.ensure(other)), "World/UUID origins did not round-trip");
            observations.put("uuidIdentityAndSavedDataRoundTrip", true);
            var attribute = player.getAttribute(PerkAttributes.MAX_MANA);
            int ordinary = ManaUtil.getMaxMana(player);
            var god = new ManaOrigin(250_000, identity.color(), identity.affinity(), true, ManaTier.GOD);
            data.set(id, god);
            int godMax = ManaUtil.getMaxMana(player);
            require(godMax - ordinary == 250_000 - identity.birthMana(), "Ars clamp erased the large birth reserve");
            for (int i = 0; i < 100; i++) require(ManaUtil.getMaxMana(player) == godMax, "Repeated recalculation inflated birth mana");
            var bonusId = location("smoke_equipment_mana");
            attribute.addTransientModifier(new AttributeModifier(bonusId, 0.25, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            int equippedGod = ManaUtil.getMaxMana(player);
            require(Math.abs(equippedGod - godMax * 1.25) <= 1, "Real native mana multiplier was lost above the Ars attribute clamp");
            attribute.removeModifier(bonusId);
            observations.put("godMaximumMana", godMax); observations.put("godWithNativeMultiplier", equippedGod);
            data.set(id, new ManaOrigin(0, identity.color(), identity.affinity(), false, ManaTier.NO_MANA));
            attribute.addTransientModifier(new AttributeModifier(bonusId, 500_000, AttributeModifier.Operation.ADD_VALUE));
            require(ManaUtil.getMaxMana(player) == 0 && ManaUtil.getManaRegen(player) == 0, "Mana-less player gained mana through native bonuses");
            var blocked = new SpellResolver(SpellContext.fromEntity(new Spell(MethodProjectile.INSTANCE, EffectIgnite.INSTANCE), player, ItemStack.EMPTY));
            require(blocked.postEvent().isCanceled(), "Mana-less cast was not rejected on the server");
            var mana = CapabilityRegistry.getMana(player); mana.setMaxMana(0); mana.addMana(10000);
            require(mana.getCurrentMana() == 0 && !ManaProfileController.reveal(player), "Mana-less origin could acquire current mana or reveal a spirit");
            var zeroRestored = ManaOrigins.load(data.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            require(!zeroRestored.ensure(id).hasMana(), "Permanent mana absence disappeared after persistence");
            observations.put("permanentZeroWithNativeBonusesCastingAndPersistence", true);
            attribute.removeModifier(bonusId); data.set(id, identity);
            ManaCapEvents.syncPlayerEvent(player); mana.setMana(80); ManaProfileController.sync(player);
            player.getInventory().setItem(0, new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.asItem()));
            player.getInventory().selected = 0; player.inventoryMenu.broadcastChanges();
            var skills = PlayerSkillsProvider.get(player); skills.resetTree(player); skills.setSkillPoints(0);
            player.giveExperiencePoints(20); xpBefore = ExpHelper.getPlayerExp(player);
            baselineMax = ManaUtil.getMaxMana(player); baselineRegen = ManaUtil.getManaRegen(player); baselineCost = cost();
            baselineRendered = ManaSpiritVisuals.renderedModels();
            prepared = true;
        } catch (Throwable error) { fail(error.toString()); done = true; prepared = true; }
    }
    private int cost() { return new SpellResolver(SpellContext.fromEntity(new Spell(MethodProjectile.INSTANCE, EffectIgnite.INSTANCE), player, ItemStack.EMPTY)).getResolveCost(); }
    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || !uiReady || done || finished || player == null || event.getServer() != player.getServer()) return;
        try {
            ticks++;
            var skills = PlayerSkillsProvider.get(player);
            if (ticks == 18) {
                require(skills.getSkillPoints() == 1 && ExpHelper.getPlayerExp(player) < xpBefore, "Native XP purchase did not debit XP and grant one native point");
                observations.put("nativeXpPurchase", true);
            }
            if (ticks == 28) require(skills.getSkillPoints() == 1 && skills.getPlayerSkills().isEmpty(), "Disconnected skill request bypassed native graph validation");
            if (ticks == 38) require(skills.getSkillPoints() == 0 && skills.getPlayerSkills().size() == 1, "Native root did not spend its point");
            if (ticks == 48) {
                require(skills.getPlayerSkills().size() == 1, "Skill request succeeded without points");
                skills.grantSkillPoints(14); // Administrative funding for the remaining integration fixtures.
                baselineMax = ManaUtil.getMaxMana(player); baselineRegen = ManaUtil.getManaRegen(player); baselineCost = cost();
            }
            if (ticks == 149) {
                require(skills.getPlayerSkills().size() == 10 && skills.getSkillPoints() == 5, "Native learning or duplicate guard lost points or bonuses");
                trainedMax = ManaUtil.getMaxMana(player); trainedRegen = ManaUtil.getManaRegen(player); trainedCost = cost();
                require(trainedMax == baselineMax + 25, "Native mana talents did not affect the actual Ars reserve exactly once");
                require(Math.abs(trainedRegen - baselineRegen - 0.3) < 0.0001, "Regeneration talent did not affect native Ars regeneration");
                require(trainedCost < baselineCost, "Elemental/generic talents did not reduce real server spell cost");
                require(Math.abs(BridgeAttributes.value(player, BridgeAttributes.WIND_POWER, 1) - 1.06) < 0.0001
                        && Math.abs(BridgeAttributes.value(player, BridgeAttributes.WIND_DURATION, 1) - 1.05) < 0.0001, "Native wind attributes did not change");
                var archive = new PlayerSkills(); archive.deserializeNBT(player.registryAccess(), skills.serializeNBT(player.registryAccess()));
                require(archive.getPlayerSkills().size() == 10 && archive.getSkillPoints() == 5, "Native talent attachment did not persist");
                observations.put("nativeLearningGraphInsufficientPointsDuplicateAndPersistence", true);
                observations.put("manaBeforeAfter", List.of(baselineMax, trainedMax)); observations.put("regenBeforeAfter", List.of(baselineRegen, trainedRegen));
                observations.put("realFireCostBeforeAfter", List.of(baselineCost, trainedCost));
            }
            if (ticks == 170) {
                var p = ManaProfileController.snapshot(player);
                require(!p.visible() && p.revealRemaining() > 0, "Reveal changed the stored hide preference or did not synchronize");
                require(ManaSpiritVisuals.profile(id) != null && ManaSpiritVisuals.profile(id).revealRemaining() > 0, "Reveal packet did not reach the real client");
            }
            if (ticks == 270) {
                require(!ManaProfileController.snapshot(player).visible() && ManaProfileController.snapshot(player).revealRemaining() == 0,
                        "Reveal did not return to the hidden preference");
                require(ManaSpiritVisuals.renderedModels() > baselineRendered, "Native Allay mana model never rendered");
                require(player.serverLevel().getEntities(net.minecraft.world.entity.EntityType.ALLAY, e -> true).isEmpty(), "Visual spirit created simulated Allay entities");
                observations.put("spiritRenderedWithoutEntityAndHiddenPreferenceRestored", true);
            }
            if (ticks == 190) player.teleportTo(player.serverLevel(), 0.5, 81, 0.5, 90, 0);
            if (ticks == 230) {
                double alignment = ManaSpiritVisuals.ownerFacingAlignment(id);
                require(alignment > 0.98, "Rendered Allay did not turn to face its owner after the owner rotated");
                observations.put("spiritOwnerFacingAfterRotation", alignment);
                player.teleportTo(player.serverLevel(), 0.5, 81, 0.5, 0, 0);
            }
            if (ticks == 275) {
                learnedBeforeDeath = skills.getPlayerSkills().size(); pointsBeforeDeath = skills.getSkillPoints(); beforeDeath = player;
                player.hurt(player.damageSources().genericKill(), 1000); // Native death -> native client respawn packet.
            }
            if (ticks >= 276 && beforeDeath != null) {
                var current = event.getServer().getPlayerList().getPlayer(id);
                if (current != null && current != beforeDeath && current.isAlive()) {
                    player = current; beforeDeath = null; skills = PlayerSkillsProvider.get(player);
                    require(ManaOrigins.get(player.getServer()).ensure(id).equals(identity.visible(false)), "Birth identity rerolled after actual death");
                    require(skills.getPlayerSkills().size() == learnedBeforeDeath && skills.getSkillPoints() == pointsBeforeDeath, "Native skill attachment lost progress on actual death");
                    require(ManaUtil.getMaxMana(player) >= trainedMax, "Native talent modifiers were not restored after actual respawn");
                    observations.put("actualDeathRespawnOriginAndNativeTalents", true);
                    player.teleportTo(player.serverLevel(), 0.5, 81, 0.5, 0, 0);
                }
            }
            if (ticks == 320) require(beforeDeath == null, "Native respawn did not complete");
            if (ticks == 365) {
                skills.resetTree(player); pointsBeforeZero = skills.getSkillPoints();
                ManaOrigins.get(player.getServer()).set(id, new ManaOrigin(0, identity.color(), identity.affinity(), false, ManaTier.NO_MANA));
                player.setGameMode(GameType.CREATIVE);
                ManaCapEvents.syncPlayerEvent(player); ManaProfileController.sync(player);
            }
            if (ticks == 380) require(skills.getPlayerSkills().isEmpty() && skills.getSkillPoints() == pointsBeforeZero,
                    "Mana-less player bypassed magical root requirements in creative mode");
            if (ticks == 400) require(skills.getPlayerSkills().size() == 1 && skills.getSkillPoints() == pointsBeforeZero - 1,
                    "Mana-less player learned a forbidden mana upgrade or could not learn the physical root");
            if (ticks == 420) {
                require(skills.getPlayerSkills().size() == 2 && skills.getSkillPoints() == pointsBeforeZero - 2,
                        "Mana-less player lost access to physical talents");
                require(ManaUtil.getMaxMana(player) == 0 && ManaUtil.getManaRegen(player) == 0,
                        "Native skill learning or creative mode restored permanent absent mana");
                observations.put("permanentZeroBlocksNativeMagicTalentsIncludingCreativeAllowsPhysical", true);
            }
            if (ticks == 430) {
                long nodes = SkillsReloader.getSkills().keySet().stream().filter(k -> k.getNamespace().equals(NS)).count();
                long trees = SkillTreesReloader.getSkillTrees().keySet().stream().filter(k -> k.getNamespace().equals(NS)).count();
                require(nodes >= 150 && trees >= 18 && SkillTreesReloader.getSkillTrees().containsKey(location("arcanum_core"))
                        && SkillTreesReloader.getSkillTrees().containsKey(location("arcanum_schools")), "Functional native trees did not load");
                observations.put("nativeArcanumNodes", nodes); observations.put("nativeSeparateTrees", trees);
                skills.resetTree(player);
                require(BridgeAttributes.value(player, BridgeAttributes.WIND_POWER, 1) == 1
                        && BridgeAttributes.value(player, BridgeAttributes.MANA_EFFICIENCY, 0) == 0, "Native reset left talent modifiers behind");
                observations.put("nativeResetRemovedModifiers", true);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, BridgeItems.DEBUG_COMPASS.toStack());
                require(!DebugController.apply(player, new DebugActionPayload((byte)2, 10000)), "Debug tool granted mana to permanent zero origin");
                observations.put("debugCannotUnlockManaLessOrigin", true);
            }
            if (ticks == 450) {
                // Explicit administrative fixture only; the debug instrument cannot perform this change.
                ManaOrigins.get(player.getServer()).set(id, identity.visible(false));
                ManaCapEvents.syncPlayerEvent(player); ManaProfileController.sync(player);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, BridgeItems.DEBUG_COMPASS.toStack());
                player.inventoryMenu.broadcastChanges();
            }
            if (ticks == 480) {
                debugOpened = Minecraft.getInstance().screen instanceof DebugScreen;
                require(debugOpened && ManaOrigins.get(player.getServer()).ensure(id).affinity() == Element.ICE, "Real item/GUI/debug affinity packet failed");
            }
            if (ticks == 500) require(ManaOrigins.get(player.getServer()).ensure(id).color() == ManaOrigin.PALETTE[3], "Debug palette packet did not change native identity color");
            if (ticks == 520) {
                require(ManaUtil.getMaxMana(player) == identity.birthMana() + 50_000, "Debug removable modifier did not change actual Ars maximum");
                require(ManaOrigins.get(player.getServer()).ensure(id).birthMana() == identity.birthMana(), "Debug reserve tuning changed birth reserve");
            }
            if (ticks == 540) require(CapabilityRegistry.getMana(player).getCurrentMana() >= ManaUtil.getMaxMana(player) - 1, "Debug refill failed to use actual Ars capability");
            if (ticks == 605) {
                require(ManaUtil.getMaxMana(player) == identity.birthMana() && player.getAttribute(PerkAttributes.MAX_MANA).getModifier(DebugController.BONUS) == null,
                        "Debug reset left its test modifier on the player");
                var before = ManaOrigins.get(player.getServer()).ensure(id);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                require(!DebugController.apply(player, new DebugActionPayload((byte)1, 0)) && before.equals(ManaOrigins.get(player.getServer()).ensure(id)),
                        "Forged debug request without the actual tool changed identity");
                observations.put("nativeDebugItemGuiPacketsColorAffinityRemovableManaAndNoToolGuard", true);
                prepareTalentExtension();
            }
            talentServerTick();
        } catch (Throwable error) { fail(error.toString()); done = true; }
    }

    // Everything below is additional 0.3.1 coverage; the earlier root-owned phases stay intact.
    private Set<ResourceLocation> initialGlyphs = Set.of();
    private Set<ResourceLocation> tierOneGlyphs = Set.of(), tierTwoGlyphs = Set.of(), tierThreeGlyphs = Set.of();
    private volatile Set<ResourceLocation> expectedGlyphSync = Set.of();
    private volatile Set<ResourceLocation> observedClientGlyphs = Set.of();
    private volatile int observedClientPoints = -1;
    private int discoveryPoints;
    private double physicalHealthBase, physicalArmorBase, physicalToughnessBase;
    private float regenerationHealth;
    private int regenerationPlayerTick;
    private int selectionFrames;
    private boolean selectionOpened, selectionCaptured, selectionClosed;

    private void prepareTalentExtension() {
        var skills = PlayerSkillsProvider.get(player);
        skills.resetTree(player);
        skills.setSkillPoints(100); // Explicit isolated-world funding; all learning uses native packets.
        discoveryPoints = skills.getSkillPoints();
        player.setGameMode(GameType.SURVIVAL);
        ManaOrigins.get(player.getServer()).set(id, identity.visible(false));
        var cap = CapabilityRegistry.getPlayerDataCap(player);
        var registry = com.hollingsworth.arsnouveau.api.registry.GlyphRegistry.getSpellpartMap();
        var starters = com.hollingsworth.arsnouveau.api.registry.GlyphRegistry.getDefaultStartingSpells();
        var base = new ArrayList<>(starters);
        // Retain one independently learned glyph outside these schools to check additive discovery.
        registry.values().stream().filter(part -> part.isEnabled() && !starters.contains(part))
                .filter(part -> part.getRegistryName().getNamespace().equals("ars_nouveau"))
                .filter(part -> {
                    var metadata = dev.arcanum.visualbridge.visual.GlyphSemantics.get(part.getRegistryName().toString());
                    return metadata != null && !metadata.elements().contains(Element.FIRE)
                            && !metadata.elements().contains(Element.SUMMONING);
                }).sorted(Comparator.comparing(part -> part.getRegistryName().toString())).findFirst().ifPresent(base::add);
        cap.setKnownGlyphs(base); // Native capability fixture, rather than fake client unlocks.
        initialGlyphs = knownGlyphs(player);
        tierOneGlyphs = eligibleGlyphs(Element.FIRE, 1);
        tierTwoGlyphs = eligibleGlyphs(Element.FIRE, 2);
        tierThreeGlyphs = eligibleGlyphs(Element.SUMMONING, 3);
        require(!tierOneGlyphs.isEmpty() && !tierTwoGlyphs.isEmpty() && !tierThreeGlyphs.isEmpty(),
                "Native Ars catalog lacks the configured tier 1/2 fire or tier 3 summoning smoke candidates");
        observations.put("discoveryCatalogTier1Fire", sortedIds(tierOneGlyphs));
        observations.put("discoveryCatalogTier2Fire", sortedIds(tierTwoGlyphs));
        observations.put("discoveryCatalogTier3Summoning", sortedIds(tierThreeGlyphs));
        CapabilityRegistry.getMana(player).setGlyphBonus(initialGlyphs.size());
        syncTalentFixture();
        NeoForge.EVENT_BUS.addListener(this::talentClientTick);
    }

    private void syncTalentFixture() {
        PacketDistributor.sendToPlayer(player, new daripher.skilltree.network.message.SyncPlayerSkillsMessage(player));
        CapabilityRegistry.EventHandler.syncPlayerCap(player);
        ManaCapEvents.syncPlayerEvent(player);
        ManaProfileController.sync(player);
    }

    private Set<ResourceLocation> knownGlyphs(net.minecraft.world.entity.player.Player actualPlayer) {
        return CapabilityRegistry.getPlayerDataCap(actualPlayer).getKnownGlyphs().stream()
                .map(com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart::getRegistryName)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private Set<ResourceLocation> eligibleGlyphs(Element school, int tier) {
        var starters = com.hollingsworth.arsnouveau.api.registry.GlyphRegistry.getDefaultStartingSpells();
        return com.hollingsworth.arsnouveau.api.registry.GlyphRegistry.getSpellpartMap().values().stream()
                .filter(part -> part.isEnabled() && !starters.contains(part) && part.getConfigTier().value == tier)
                .filter(part -> !part.getRegistryName().equals(location("glyph_hurricane")))
                .filter(part -> {
                    var metadata = dev.arcanum.visualbridge.visual.GlyphSemantics.get(part.getRegistryName().toString());
                    return metadata != null && metadata.elements().contains(school);
                }).map(com.hollingsworth.arsnouveau.api.spell.AbstractSpellPart::getRegistryName)
                .filter(glyph -> !initialGlyphs.contains(glyph))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static List<String> sortedIds(Set<ResourceLocation> ids) {
        return ids.stream().map(ResourceLocation::toString).sorted().toList();
    }

    @SafeVarargs
    private final Set<ResourceLocation> unionGlyphs(Set<ResourceLocation>... sets) {
        var result = new HashSet<ResourceLocation>();
        for (var set : sets) result.addAll(set);
        return Set.copyOf(result);
    }

    private void talentClientTick(ClientTickEvent.Post event) {
        if (finished || done || ticks < 605) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            int[] at = {610,620,630,640,650,660,670,690,700,750,760,770,780,790,850,860,
                    870,880,890,900,910,920,930,940,950,960,1030,1040,1050,1060,1070,
                    1090,1100,1110,1120,1130,1140,1150,1160,1170};
            String[] nodes = {"school_fire_root","school_fire_discovery_1","school_fire_1","school_fire_discovery_1",
                    "school_fire_2","school_fire_discovery_1","school_fire_3","school_fire_discovery_1","school_fire_discovery_1",
                    "school_fire_4","school_fire_5","school_fire_discovery_2","school_fire_6","school_fire_discovery_2",
                    "school_summoning_root","school_summoning_discovery_3","school_summoning_1","school_summoning_2",
                    "school_summoning_3","school_summoning_4","school_summoning_5","school_summoning_6",
                    "school_summoning_7","school_summoning_8","school_summoning_9","school_summoning_discovery_3",
                    "school_fire_root","school_fire_discovery_1","schools_root","core_root","defence_armor_1",
                    "core_root","core_vitality_1","defence_health_percent_1","defence_armor_1","defence_toughness_1",
                    "defence_regeneration_1","weapons_root","weapon_sword_1","weapon_sword_1"};
            for (int index = 0; index < at.length; index++) if (once(at[index])) learn(nodes[index]);
            if (once(725) || once(830) || once(995)) {
                observedClientGlyphs = knownGlyphs(mc.player);
                observedClientPoints = PlayerSkillsProvider.get(mc.player).getSkillPoints();
                require(observedClientGlyphs.equals(expectedGlyphSync), "Native Ars knownGlyphs synchronization disagrees with the server");
                require(CapabilityRegistry.getMana(mc.player).getGlyphBonus() >= observedClientGlyphs.size(),
                        "Native Ars glyph mana bonus synchronization was lost");
            }
            if (once(1200)) {
                mc.setScreen(new daripher.skilltree.client.screen.SkillTreeSelectionScreen());
                selectionOpened = true;
            }
            // Count client frames here: this native screen can pause the integrated server.
            if (selectionOpened && !selectionClosed) {
                selectionFrames++;
                if (selectionFrames == 12 && mc.screen instanceof daripher.skilltree.client.screen.SkillTreeSelectionScreen selection) {
                    int arcanumButtons = 0;
                    var iconField = daripher.skilltree.client.widget.SkillTreeSelectionButton.class.getDeclaredField("iconStack");
                    iconField.setAccessible(true);
                    for (var child : selection.children()) {
                        if (!(child instanceof daripher.skilltree.client.widget.SkillTreeSelectionButton button)) continue;
                        if (!(button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text)
                                || !text.getKey().startsWith(NS + ":")) continue;
                        arcanumButtons++;
                        require(button.getX() >= 0 && button.getY() >= 0 && button.getX() + button.getWidth() <= selection.width
                                && button.getY() + button.getHeight() <= selection.height, "Native tree selector exceeds the actual viewport");
                        require(iconField.get(button) instanceof ItemStack stack && !stack.isEmpty(), "Native Arcanum tree selector lacks its runtime item icon");
                    }
                    require(arcanumButtons == 19, "Native tree selection did not expose all 19 separate Arcanum item icons");
                    observations.put("nativeSelectionRuntimeItemIcons", arcanumButtons);
                    photograph(mc, "arcanum-19-tree-selection.png"); selectionCaptured = true;
                }
                if (selectionFrames >= 30) { mc.setScreen(null); selectionClosed = true; }
            }
        } catch (Throwable error) { fail(error.toString()); done = true; }
    }

    private void talentServerTick() {
        if (ticks <= 605) return;
        var skills = PlayerSkillsProvider.get(player);
        if (ticks == 628 || ticks == 648 || ticks == 668) {
            int expected = ticks == 628 ? 1 : ticks == 648 ? 2 : 3;
            require(skills.getPlayerSkills().size() == expected && skills.getSkillPoints() == discoveryPoints - expected,
                    "Discovery skipped its required percentage studies or consumed a rejected point");
            require(knownGlyphs(player).equals(initialGlyphs), "A root or early percentage talent granted elemental glyphs");
        }
        if (ticks == 678) {
            require(skills.getPlayerSkills().size() == 4 && skills.getSkillPoints() == discoveryPoints - 4,
                    "The three native percentage nodes did not learn in order");
            require(GlyphProgression.reconcile(player) == 0 && knownGlyphs(player).equals(initialGlyphs),
                    "Numeric school ranks granted glyphs without their separate discovery node");
            observations.put("nativeThreePercentageStudiesNoGlyphUntilDiscovery", true);
        }
        if (ticks == 715) {
            require(skills.getPlayerSkills().size() == 5 && skills.getSkillPoints() == discoveryPoints - 5,
                    "Discovery or its duplicate consumed incorrect native points");
            checkGlyphDiscovery(unionGlyphs(initialGlyphs, tierOneGlyphs), "fireTier1AfterRank3");
        }
        if (ticks == 740 || ticks == 840 || ticks == 1010) {
            require(observedClientGlyphs.equals(expectedGlyphSync) && observedClientPoints == skills.getSkillPoints(),
                    "Native Ars/PST capabilities did not synchronize the learned discovery and points to the real client");
        }
        if (ticks == 778) {
            require(skills.getPlayerSkills().size() == 7 && skills.getSkillPoints() == discoveryPoints - 7,
                    "Tier 2 discovery bypassed the sixth percentage study");
            require(knownGlyphs(player).equals(unionGlyphs(initialGlyphs, tierOneGlyphs)), "Tier 2 glyphs appeared before their discovery");
        }
        if (ticks == 810) {
            require(skills.getPlayerSkills().size() == 9 && skills.getSkillPoints() == discoveryPoints - 9,
                    "Tier 2 native discovery lost its point or preceding studies");
            checkGlyphDiscovery(unionGlyphs(initialGlyphs, tierOneGlyphs, tierTwoGlyphs), "fireTier2AfterRank6");
        }
        if (ticks == 868) {
            require(skills.getPlayerSkills().size() == 10 && skills.getSkillPoints() == discoveryPoints - 10,
                    "Tier 3 discovery jumped from its school root");
        }
        if (ticks == 980) {
            require(skills.getPlayerSkills().size() == 20 && skills.getSkillPoints() == discoveryPoints - 20,
                    "Tier 3 native discovery did not require its nine percentage studies");
            checkGlyphDiscovery(unionGlyphs(initialGlyphs, tierOneGlyphs, tierTwoGlyphs, tierThreeGlyphs), "summoningTier3AfterRank9");
            require(!knownGlyphs(player).contains(location("glyph_hurricane")), "Elemental discoveries incorrectly granted the independent Hurricane glyph");
            observations.put("nativeDiscoveryNoSkipRealArsTiersAdditiveAndIndependentHurricane", true);
        }
        if (ticks == 1020) {
            var previouslyKnown = knownGlyphs(player);
            ManaOrigins.get(player.getServer()).set(id, new ManaOrigin(0, identity.color(), identity.affinity(), false, ManaTier.NO_MANA));
            CapabilityRegistry.getPlayerDataCap(player).setKnownGlyphs(initialGlyphs.stream()
                    .map(com.hollingsworth.arsnouveau.api.registry.GlyphRegistry::getSpellPart).filter(Objects::nonNull).toList());
            require(GlyphProgression.reconcile(player) == 0 && knownGlyphs(player).equals(initialGlyphs),
                    "NO_MANA reconciled previously learned discovery nodes into new Ars glyphs");
            require(previouslyKnown.equals(expectedGlyphSync), "Previously discovered native glyphs changed unexpectedly");
            // Restore the previously observed native discoveries, then test reset persistence.
            // Both capability replacements are explicit server fixtures confined to this new world.
            CapabilityRegistry.getPlayerDataCap(player).setKnownGlyphs(previouslyKnown.stream()
                    .map(com.hollingsworth.arsnouveau.api.registry.GlyphRegistry::getSpellPart).filter(Objects::nonNull).toList());
            skills.resetTree(player);
            require(knownGlyphs(player).equals(previouslyKnown), "Native PST reset erased permanent Ars glyph discoveries");
            observations.put("nativeTalentResetPreservesArsGlyphDiscoveries", true);
            CapabilityRegistry.getPlayerDataCap(player).setKnownGlyphs(initialGlyphs.stream()
                    .map(com.hollingsworth.arsnouveau.api.registry.GlyphRegistry::getSpellPart).filter(Objects::nonNull).toList());
            skills.setSkillPoints(20); player.setGameMode(GameType.CREATIVE);
            syncTalentFixture();
        }
        if (ticks == 1080) {
            require(skills.getPlayerSkills().size() == 2 && skills.getSkillPoints() == 18,
                    "NO_MANA creative learned a magical discovery/root or failed to learn physical defence");
            require(GlyphProgression.reconcile(player) == 0 && knownGlyphs(player).equals(initialGlyphs)
                            && ManaUtil.getMaxMana(player) == 0 && ManaUtil.getManaRegen(player) == 0,
                    "NO_MANA acquired glyphs, mana or regeneration during native discovery requests");
            observations.put("noManaDiscoveryReconcileAndNativeCreativeLearningGuard", true);
            skills.resetTree(player); skills.setSkillPoints(100);
            ManaOrigins.get(player.getServer()).set(id, identity.visible(false)); player.setGameMode(GameType.SURVIVAL);
            player.removeAllEffects(); player.serverLevel().getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.getServer());
            physicalHealthBase = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            physicalArmorBase = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
            physicalToughnessBase = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS);
            syncTalentFixture();
        }
        if (ticks == 1180) {
            require(skills.getPlayerSkills().size() == 8 && skills.getSkillPoints() == 92, "Native physical learning/duplicate guard lost its points");
            double maxHealth = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            double armor = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
            double toughness = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS);
            require(Math.abs(maxHealth - (physicalHealthBase + 1.5) * 1.01) < 0.0001,
                    "Native life flat/percentage talents did not modify actual maximum health");
            require(Math.abs(armor - physicalArmorBase - .25) < 0.0001 && Math.abs(toughness - physicalToughnessBase - .1) < 0.0001,
                    "Native defence talents did not modify actual armor and toughness");
            observations.put("nativeHealthArmorToughnessBeforeAfter", List.of(
                    List.of(physicalHealthBase, maxHealth), List.of(physicalArmorBase, armor), List.of(physicalToughnessBase, toughness)));
            float sword = nativeMeleeDamage(new ItemStack(net.minecraft.world.item.Items.IRON_SWORD), ItemStack.EMPTY);
            float stick = nativeMeleeDamage(new ItemStack(net.minecraft.world.item.Items.STICK), ItemStack.EMPTY);
            float offhand = nativeMeleeDamage(new ItemStack(net.minecraft.world.item.Items.STICK), new ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
            require(Math.abs(stick - 4) < .001 && Math.abs(sword - stick * 1.02) < .001 && Math.abs(offhand - sword) < .001,
                    "Native sword damage condition did not affect real hurt events or ignored its documented either-hand condition");
            observations.put("nativeMeleeDamageSwordStickOffhandSword", List.of(sword, stick, offhand));
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.setHealth(player.getMaxHealth() - 3); player.getFoodData().setFoodLevel(20);
            regenerationHealth = player.getHealth(); regenerationPlayerTick = player.tickCount;
        }
        if (ticks >= 1260 && player.tickCount - regenerationPlayerTick >= 80) {
            require(player.tickCount - regenerationPlayerTick == 80 && Math.abs(player.getHealth() - regenerationHealth - .1) < .0001,
                    "Native 40-tick recovery did not heal the actual player twice with vanilla natural regeneration disabled");
            observations.put("nativeRegenerationActualHealthOver80Ticks", List.of(regenerationHealth, player.getHealth()));
            require(selectionCaptured && selectionClosed, "Native separate-tree selection screenshot did not complete");
            long nodes = SkillsReloader.getSkills().keySet().stream().filter(key -> key.getNamespace().equals(NS)).count();
            long trees = SkillTreesReloader.getSkillTrees().keySet().stream().filter(key -> key.getNamespace().equals(NS)).count();
            require(nodes >= 301 && trees == 19, "Expanded native resources did not include Temporal and all 19 trees");
            observations.put("nativeArcanumNodes", nodes); observations.put("nativeSeparateTrees", trees);
            observations.put("nativePhysicalDefencePeriodicRecoveryAndWeaponConditions", true);
            player.getServer().saveEverything(false, true, true); done = true;
        }
    }

    private void checkGlyphDiscovery(Set<ResourceLocation> expected, String phase) {
        GlyphProgression.reconcile(player);
        require(knownGlyphs(player).equals(expected), "Ars real configured tier/catalog discovery mismatch at " + phase);
        var mana = CapabilityRegistry.getMana(player);
        int bonus = mana.getGlyphBonus(); long count = GlyphProgression.unlockedCount();
        for (int index = 0; index < 100; index++) require(GlyphProgression.reconcile(player) == 0,
                "Repeated native discovery was not idempotent at " + phase);
        require(knownGlyphs(player).equals(expected) && mana.getGlyphBonus() == bonus && GlyphProgression.unlockedCount() == count,
                "Repeated discovery inflated glyphs, mana glyph bonus or unlock counter at " + phase);
        require(bonus >= expected.size(), "Ars native discovery mana bonus did not match known glyph count at " + phase);
        expectedGlyphSync = expected;
        observations.put(phase, Map.of("knownGlyphs", sortedIds(expected), "nativeGlyphManaBonus", bonus, "idempotentReconciles", 100));
    }

    private float nativeMeleeDamage(ItemStack mainHand, ItemStack offHand) {
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, mainHand);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, offHand);
        var target = net.minecraft.world.entity.EntityType.COW.create(player.serverLevel());
        if (target == null) throw new IllegalStateException("Native cow damage fixture unavailable");
        target.setNoAi(true); target.moveTo(4.5, 81, 2.5, 0, 0); player.serverLevel().addFreshEntity(target);
        float before = target.getHealth();
        require(target.hurt(player.damageSources().playerAttack(player), 4), "Native melee damage fixture was rejected");
        float damage = before - target.getHealth(); target.discard(); return damage;
    }
    private void verifyDebugControls(Minecraft mc, String page) {
        require(mc.screen instanceof DebugScreen, "Native debug screen missing for " + page);
        if (!(mc.screen instanceof DebugScreen screen)) return;
        int visible = 0;
        for (var child : screen.children()) if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.visible) {
            visible++;
            require(widget.getX() >= 0 && widget.getY() >= 0
                    && widget.getX() + widget.getWidth() <= screen.width
                    && widget.getY() + widget.getHeight() <= screen.height,
                    "Native debug widget outside viewport: " + page + " " + widget.getMessage().getString());
        }
        require(visible >= (page.equals("affinity") ? 28 : 12), "Native debug tab omitted controls: " + page);
        observations.put("nativeDebugVisibleControls_" + page, visible);
    }
    private void photograph(Minecraft mc, String name) {
        pending++;
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            if (!Files.isRegularFile(directory.resolve("screenshots").resolve(name))) fail("Missing runtime screenshot " + name);
            else screenshots++;
            pending--;
        });
    }
    private void require(boolean condition, String message) { if (!condition) fail(message); }
    private void fail(String message) { if (!failures.contains(message)) failures.add(message); LOGGER.error("AVB_PROGRESSION_SMOKE_FAIL: {}", message); }
    private void finish(Minecraft mc) {
        if (finished) return; finished = true;
        try {
            if (directory != null) {
                observations.put("screenshots", screenshots);
                var report = new LinkedHashMap<String, Object>();
                report.put("status", done && failures.isEmpty() ? "PASS" : "FAIL"); report.put("time", Instant.now().toString());
                report.put("world", worldName); report.put("scope", "Real integrated Minecraft 1.21.1 NeoForge/Ars/PST: native packets, XP purchase, graph/points/duplicate guards, actual mana/regen/cost, huge/zero mana, SavedData, native death/respawn, Allay rendering, native discovery after 3/6/9 studies, Ars glyph capability synchronization/idempotency, real health/armor/recovery/weapon damage and 19 runtime tree item icons");
                report.put("fixture", "Explicit birth reserves and native attribute modifiers are administrative test fixtures, not fixed amounts per birth category. One point is purchased through the native XP packet; remaining points are funded for coverage.");
                report.put("observations", observations); report.put("failures", failures);
                Files.writeString(directory.resolve("progression-smoke-report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
            }
        } catch (Throwable error) { LOGGER.error("Progression report failed", error); }
        LOGGER.info("AVB_PROGRESSION_SMOKE_RESULT: {}", done && failures.isEmpty() ? "PASS" : "FAIL"); mc.stop();
    }
}
