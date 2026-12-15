package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.event.SpellDamageEvent;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectCrush;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.FlightVisuals;
import dev.arcanum.visualbridge.common.spell.CrushRules;
import dev.arcanum.visualbridge.network.BridgeNetwork;
import dev.arcanum.visualbridge.network.CrushMarkPayload;
import dev.arcanum.visualbridge.progression.ManaOrigin;
import dev.arcanum.visualbridge.progression.ManaOrigins;
import dev.arcanum.visualbridge.progression.ManaTier;
import dev.arcanum.visualbridge.server.CrushController;
import dev.arcanum.visualbridge.visual.GlyphSemantics;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Isolated native Ars cast smoke. Creates only a new world beneath runs/visual-smoke. */
public final class CrushGameplaySmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int WAIT_FOR_CAST_TICKS = 40;
    private final String worldName = "arcanum-crush-gameplay-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final Map<String, Object> observations = new LinkedHashMap<>();
    private final Map<Integer, CopyOnWriteArrayList<Integer>> clientPhases = new ConcurrentHashMap<>();
    private final List<Long> effectMarkTimes = new CopyOnWriteArrayList<>();
    private volatile boolean safeDirectory, prepared, uiReady, done, finished;
    private boolean worldRequested, setupRequested, handlerWrapped, escapeMovementApplied;
    private volatile int primaryTargetId = -1, escapingTargetId = -1;
    private Path directory;
    private ServerLevel level;
    private ServerPlayer player;
    private Husk primaryTarget, escapingTarget;
    private ItemStack book;
    private Spell spell;
    private int ticks, stage, primaryCastAt = -1, escapeCastAt = -1, escapeMarkedAt = -1;
    private int castEvents, primaryPreEvents, escapePreEvents;
    private int primaryDamageEvents, escapeDamageEvents;
    private long primaryMarkTime = -1, escapeMarkTime = -1, primaryDamageTime = -1;
    private double primaryHealthBefore, primaryDamage, primaryManaCost, primaryManaBefore, primaryManaAfter;
    private double escapeHealthBefore, escapeManaCost, escapeManaBefore, escapeManaAfter;
    private long impactBaseline, fallCandidateBaseline;
    private long impactSoundBaseline;
    private Consumer<CrushMarkPayload> previousClientHandler = ignored -> {};

    public CrushGameplaySmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::spellCast);
        NeoForge.EVENT_BUS.addListener(this::spellDamage);
        NeoForge.EVENT_BUS.addListener(this::effectPre);
        LOGGER.info("AVB_CRUSH_GAMEPLAY_SMOKE_START: native Ars projectile cast, delayed damage and escape");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Crush gameplay smoke timed out");
            wrapClientHandler();
            if (!worldRequested && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke")))
                    throw new IllegalStateException("Unsafe smoke directory: " + directory);
                safeDirectory = true;
                if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) { onboarding.onClose(); return; }
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.bobView().set(false);
                mc.options.renderDistance().set(6);
                mc.options.simulationDistance().set(6);
                mc.options.framerateLimit().set(60);
                mc.options.fov().set(80);
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.CREATIVE, false, Difficulty.NORMAL, true,
                                rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(23011984L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (!setupRequested && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                observations.put("selectedResourcePacks", mc.getResourcePackRepository().getSelectedIds());
                MinecraftServer server = mc.getSingleplayerServer();
                UUID playerId = mc.player.getUUID();
                server.execute(() -> prepare(server, playerId));
            }
            if (mc.player != null && mc.level != null) {
                uiReady = mc.screen == null;
                if (uiReady) {
                    mc.player.setXRot(5.0F);
                    mc.options.keyUse.setDown(false);
                }
            }
            if (done) finish(mc);
        } catch (Throwable error) {
            fail(error.toString());
            finish(mc);
        }
    }

    private void wrapClientHandler() {
        if (handlerWrapped || BridgeNetwork.CLIENT_CRUSH_MARK == null) return;
        previousClientHandler = BridgeNetwork.CLIENT_CRUSH_MARK;
        BridgeNetwork.CLIENT_CRUSH_MARK = payload -> {
            clientPhases.computeIfAbsent(payload.targetEntityId(), ignored -> new CopyOnWriteArrayList<>())
                    .add(payload.phase());
            previousClientHandler.accept(payload);
        };
        handlerWrapped = true;
    }

    private void prepare(MinecraftServer server, UUID playerId) {
        try {
            player = server.getPlayerList().getPlayer(playerId);
            if (!safeDirectory || player == null) throw new IllegalStateException("Missing safe isolated fixture player");
            level = player.serverLevel();
            level.setDayTime(6000);
            for (int x = -16; x <= 16; x++) for (int z = -12; z <= 28; z++)
                level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            ManaOrigins.get(server).set(player.getUUID(), new ManaOrigin(1500, 0x75B9FF,
                    GlyphSemantics.Element.ARCANE, true, ManaTier.NORMAL));
            primaryTarget = makeTarget(level, new Vec3(0.5, 81, 8.5));
            primaryTargetId = primaryTarget.getId();
            player.teleportTo(level, 0.5, 81, 0.5, 0, 5.0F);
            player.setGameMode(GameType.SURVIVAL);
            player.getAbilities().invulnerable = true;
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            player.getInventory().selected = 0;
            spell = new Spell(MethodProjectile.INSTANCE, EffectCrush.INSTANCE);
            book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.asItem());
            SpellCasterRegistry.from(book).setSpell(spell).saveToStack(book);
            player.setItemInHand(InteractionHand.MAIN_HAND, book);
            player.inventoryMenu.broadcastChanges();
            var mana = CapabilityRegistry.getMana(player);
            if (mana == null) throw new IllegalStateException("Ars mana capability is unavailable");
            mana.setBookTier(((SpellBook) book.getItem()).getTier().value);
            mana.setMaxMana(1500);
            mana.setMana(750);
            mana.syncToClient(player);
            impactBaseline = FlightVisuals.impactCount();
            fallCandidateBaseline = FlightVisuals.crushFallCandidates();
            impactSoundBaseline = CrushController.impactSounds();
            prepared = true;
            LOGGER.info("AVB_CRUSH_GAMEPLAY_SMOKE_PREPARED: mana={} target={}", mana.getCurrentMana(), primaryTargetId);
        } catch (Throwable error) {
            fail(error.toString());
            prepared = true;
            done = true;
        }
    }

    private static Husk makeTarget(ServerLevel level, Vec3 position) {
        Husk target = EntityType.HUSK.create(level);
        if (target == null) throw new IllegalStateException("Husk fixture could not be created");
        var health = target.getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(100.0);
        target.setHealth(100.0F);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.setPos(position);
        if (!level.addFreshEntity(target)) throw new IllegalStateException("Husk fixture could not be added");
        return target;
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || done || finished || player == null || event.getServer() != player.getServer()) return;
        try {
            ticks++;
            if (!uiReady) return;
            if (stage == 0 && ticks >= WAIT_FOR_CAST_TICKS) castPrimary();
            if (stage == 1) progressPrimary();
            if (stage == 2) castEscape();
            if (stage == 3) progressEscape();
        } catch (Throwable error) {
            fail(error.toString());
            done = true;
        }
    }

    private void castPrimary() {
        primaryHealthBefore = primaryTarget.getHealth();
        var mana = CapabilityRegistry.getMana(player);
        primaryManaBefore = mana.getCurrentMana();
        SpellResolver resolver = resolver();
        primaryManaCost = resolver.getResolveCost();
        if (primaryManaBefore < primaryManaCost) throw new IllegalStateException("Fixture lacks mana for the real Crush cast");
        boolean cast = resolver.onCast(book, level);
        primaryManaAfter = mana.getCurrentMana();
        require(cast, "Ars SpellResolver rejected MethodProjectile + glyph_crush");
        requireNear(primaryManaBefore - primaryManaAfter, primaryManaCost,
                "The first native cast did not debit its exact single mana cost");
        List<EntityProjectileSpell> projectiles = projectilesFor(primaryTarget);
        require(!projectiles.isEmpty(), "Ars cast did not create its real spell projectile");
        primaryCastAt = ticks;
        stage = 1;
        observations.put("firstCast", Map.of("method", "ars_nouveau:glyph_projectile", "effect", "ars_nouveau:glyph_crush",
                "resolverAccepted", cast, "manaCost", primaryManaCost, "manaBefore", primaryManaBefore,
                "manaAfter", primaryManaAfter, "projectilesSpawned", projectiles.size()));
        LOGGER.info("AVB_CRUSH_GAMEPLAY_SMOKE_CAST: primary manaCost={} projectileCount={}", primaryManaCost, projectiles.size());
    }

    private void progressPrimary() {
        if (primaryDamageEvents == 0 && ticks > primaryCastAt + 160)
            throw new IllegalStateException("Native projectile never marked and resolved the target");
        if (primaryDamageEvents == 0 || CrushController.activeCount() != 0 || ticks <= primaryCastAt + 30) return;
        require(primaryPreEvents == 1, "Expected one native EffectCrush entity hit for the primary target");
        require(primaryDamageEvents == 1, "Expected exactly one native Ars damage callback");
        require(primaryMarkTime >= 0 && primaryDamageTime - primaryMarkTime >= 20,
                "Native Crush damage arrived before the 12 tick mark and 8 tick fall window");
        requireNear(primaryHealthBefore - primaryTarget.getHealth(), primaryDamage,
                "The primary target health loss did not match the one Ars damage callback");
        observations.put("primaryImpact", Map.of("preEvents", primaryPreEvents, "arsDamageEvents", primaryDamageEvents,
                "healthBefore", primaryHealthBefore, "healthAfter", primaryTarget.getHealth(),
                "nativeDamage", primaryDamage, "reactionTicks", primaryDamageTime - primaryMarkTime,
                "serverAnvilImpactSounds", CrushController.impactSounds() - impactSoundBaseline,
                "clientPhases", phaseNames(primaryTargetId)));

        primaryTarget.discard();
        escapingTarget = makeTarget(level, new Vec3(0.5, 81, 8.5));
        escapingTargetId = escapingTarget.getId();
        stage = 2;
    }

    private void castEscape() {
        escapeHealthBefore = escapingTarget.getHealth();
        var mana = CapabilityRegistry.getMana(player);
        escapeManaBefore = mana.getCurrentMana();
        SpellResolver resolver = resolver();
        escapeManaCost = resolver.getResolveCost();
        if (escapeManaBefore < escapeManaCost) throw new IllegalStateException("Fixture lacks mana for the escape scenario");
        boolean cast = resolver.onCast(book, level);
        escapeManaAfter = mana.getCurrentMana();
        require(cast, "Ars SpellResolver rejected the escape-scenario Crush cast");
        requireNear(escapeManaBefore - escapeManaAfter, escapeManaCost,
                "The escape-scenario cast did not debit its single native mana cost");
        require(!projectilesFor(escapingTarget).isEmpty(), "Escape cast did not create its real Ars projectile");
        escapeCastAt = ticks;
        stage = 3;
        observations.put("escapeCast", Map.of("resolverAccepted", cast, "manaCost", escapeManaCost,
                "manaBefore", escapeManaBefore, "manaAfter", escapeManaAfter));
    }

    private void progressEscape() {
        if (escapeDamageEvents > 0) throw new IllegalStateException("The escaped target still received Crush damage");
        if (escapeMarkTime >= 0 && !escapeMovementApplied && level.getGameTime() >= escapeMarkTime + 2) {
            escapingTarget.setPos(escapingTarget.getX() + 4.0, escapingTarget.getY(), escapingTarget.getZ());
            escapingTarget.setDeltaMovement(Vec3.ZERO);
            escapeMovementApplied = true;
            require(!CrushRules.insideMark(escapingTarget.getX(), escapingTarget.getZ(),
                    0.5, 8.5, 0.85), "Escape fixture did not leave its marked ground circle");
        }
        if (escapeMovementApplied && escapeMarkTime >= 0 && CrushController.activeCount() == 0
                && level.getGameTime() >= escapeMarkTime + 14) {
            require(escapePreEvents == 1, "Expected one native EffectCrush hit before the target escaped");
            require(escapeDamageEvents == 0 && escapingTarget.getHealth() == escapeHealthBefore,
                    "Escaping during the mark phase did not cancel Crush damage");
            require(phaseNames(primaryTargetId).equals(List.of("MARK", "FALL", "IMPACT")),
                    "Client did not receive the primary MARK → FALL → IMPACT sequence");
            require(phaseNames(escapingTargetId).equals(List.of("MARK", "CANCEL")),
                    "Client did not receive MARK → CANCEL for the escaped target");
            require(CrushController.impactSounds() - impactSoundBaseline == 1,
                    "Expected exactly one server-side anvil-land sound for the successful hit and none for escape");
            require(castEvents == 2, "The two integration scenarios did not use exactly two Ars cast events");
            observations.put("escape", Map.of("preEvents", escapePreEvents, "arsDamageEvents", escapeDamageEvents,
                    "healthBefore", escapeHealthBefore, "healthAfter", escapingTarget.getHealth(),
                    "movedOutOfMark", escapeMovementApplied, "clientPhases", phaseNames(escapingTargetId),
                    "totalServerAnvilImpactSounds", CrushController.impactSounds() - impactSoundBaseline));
            observations.put("clientVisualCounters", Map.of(
                    "impactDelta", FlightVisuals.impactCount() - impactBaseline,
                    "fallCandidateDelta", FlightVisuals.crushFallCandidates() - fallCandidateBaseline,
                    "pendingCrushesAtEnd", FlightVisuals.pendingCrushes()));
            observations.put("manaChargedOncePerArsCast", true);
            done = true;
            LOGGER.info("AVB_CRUSH_GAMEPLAY_SMOKE_DONE: primaryDamageEvents={} escapeDamageEvents={}",
                    primaryDamageEvents, escapeDamageEvents);
        } else if (escapeCastAt >= 0 && ticks > escapeCastAt + 160) {
            throw new IllegalStateException("Escape scenario did not reach the mark/cancel path");
        }
    }

    private SpellResolver resolver() {
        Spell stored = SpellCasterRegistry.from(book).getSpell();
        if (stored.isEmpty() || !stored.unsafeList().contains(EffectCrush.INSTANCE))
            throw new IllegalStateException("SpellBook recipe lost glyph_crush");
        return new SpellResolver(SpellContext.fromEntity(stored, player, book));
    }

    private List<EntityProjectileSpell> projectilesFor(Entity target) {
        return level.getEntitiesOfClass(EntityProjectileSpell.class,
                target.getBoundingBox().inflate(40, 12, 40), projectile -> projectile.resolver() != null
                        && projectile.resolver().spell.unsafeList().contains(EffectCrush.INSTANCE)
                        && projectile.getOwner() == player && !projectile.isRemoved());
    }

    private void spellCast(SpellCastEvent event) {
        if (player != null && event.getEntity() == player) castEvents++;
    }

    private void effectPre(EffectResolveEvent.Pre event) {
        if (player == null || event.world.isClientSide || event.shooter != player
                || event.resolveEffect != EffectCrush.INSTANCE || !(event.rayTraceResult instanceof EntityHitResult hit)) return;
        if (hit.getEntity() == primaryTarget) {
            primaryPreEvents++;
            primaryMarkTime = level.getGameTime();
            effectMarkTimes.add(primaryMarkTime);
        } else if (hit.getEntity() == escapingTarget) {
            escapePreEvents++;
            escapeMarkTime = level.getGameTime();
            escapeMarkedAt = ticks;
            effectMarkTimes.add(escapeMarkTime);
        }
    }

    private void spellDamage(SpellDamageEvent.Post event) {
        if (player == null || event.caster != player || event.context == null
                || !event.context.getSpell().unsafeList().contains(EffectCrush.INSTANCE)) return;
        if (event.target == primaryTarget) {
            primaryDamageEvents++;
            primaryDamage = event.damage;
            primaryDamageTime = level.getGameTime();
        } else if (event.target == escapingTarget) {
            escapeDamageEvents++;
        }
    }

    private List<String> phaseNames(int targetId) {
        List<Integer> phases = clientPhases.getOrDefault(targetId, new CopyOnWriteArrayList<>());
        List<String> names = new ArrayList<>(phases.size());
        for (int phase : phases) names.add(switch (phase) {
            case CrushMarkPayload.MARK -> "MARK";
            case CrushMarkPayload.FALL -> "FALL";
            case CrushMarkPayload.CANCEL -> "CANCEL";
            case CrushMarkPayload.IMPACT -> "IMPACT";
            default -> "UNKNOWN:" + phase;
        });
        return names;
    }

    private void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private void requireNear(double actual, double expected, String message) {
        if (!Double.isFinite(actual) || Math.abs(actual - expected) > 0.001) throw new IllegalStateException(message
                + " (actual=" + actual + ", expected=" + expected + ")");
    }
    private void fail(String message) {
        if (!failures.contains(message)) failures.add(message);
        LOGGER.error("AVB_CRUSH_GAMEPLAY_SMOKE_FAIL: {}", message);
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        if (mc.getSingleplayerServer() != null) mc.getSingleplayerServer().execute(() -> {
            if (primaryTarget != null) primaryTarget.discard();
            if (escapingTarget != null) escapingTarget.discard();
        });
        try {
            if (safeDirectory) {
                observations.put("castEvents", castEvents);
                observations.put("effectMarkGameTimes", effectMarkTimes);
                observations.put("manaPaidForPrimary", primaryManaBefore - primaryManaAfter);
                observations.put("manaPaidForEscape", escapeManaBefore - escapeManaAfter);
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("status", done && failures.isEmpty() ? "PASS" : "FAIL");
                report.put("time", Instant.now().toString());
                report.put("world", worldName);
                report.put("scope", "Ars SpellBook MethodProjectile + glyph_crush, native SpellResolver mana charge, actual projectile hit, delayed server damage, client MARK/FALL/IMPACT packet sequence and escape cancellation");
                report.put("fixture", "Two real Ars projectile casts in a newly created flat test world. The second target moves outside the ground mark after MARK and before FALL.");
                report.put("observations", observations);
                report.put("failures", failures);
                Files.writeString(directory.resolve("crush-gameplay-smoke-report.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(report));
            }
        } catch (Throwable error) { LOGGER.error("Crush gameplay smoke report failed", error); }
        LOGGER.info("AVB_CRUSH_GAMEPLAY_SMOKE_RESULT: {}", failures.isEmpty() && done ? "PASS" : "FAIL");
        mc.stop();
    }
}
