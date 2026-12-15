package dev.arcanum.visualbridge.smoke;

import com.google.gson.GsonBuilder;
import com.hollingsworth.arsnouveau.api.event.EffectResolveEvent;
import com.hollingsworth.arsnouveau.api.event.SpellCastEvent;
import com.hollingsworth.arsnouveau.api.registry.SpellCasterRegistry;
import com.hollingsworth.arsnouveau.api.spell.Spell;
import com.hollingsworth.arsnouveau.api.spell.SpellContext;
import com.hollingsworth.arsnouveau.api.spell.SpellResolver;
import com.hollingsworth.arsnouveau.common.entity.EntityProjectileSpell;
import com.hollingsworth.arsnouveau.common.items.SpellBook;
import com.hollingsworth.arsnouveau.common.spell.effect.EffectIgnite;
import com.hollingsworth.arsnouveau.common.spell.method.MethodProjectile;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import com.hollingsworth.arsnouveau.setup.registry.ItemsRegistry;
import com.mojang.logging.LogUtils;
import dev.arcanum.visualbridge.client.TornadoVisuals;
import dev.arcanum.visualbridge.client.ArcanumProjectileRenderer;
import dev.arcanum.visualbridge.common.spell.EffectHurricane;
import dev.arcanum.visualbridge.common.spell.HurricaneFireRules;
import dev.arcanum.visualbridge.progression.ManaOrigin;
import dev.arcanum.visualbridge.progression.ManaOrigins;
import dev.arcanum.visualbridge.progression.ManaTier;
import dev.arcanum.visualbridge.server.TornadoController;
import dev.arcanum.visualbridge.visual.ElementalStyle;
import dev.arcanum.visualbridge.visual.GlyphSemantics;
import dev.arcanum.visualbridge.visual.SpellVisualKey;
import dev.arcanum.visualbridge.visual.VisualProfiles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Real Ars recipes in a newly created development world, isolated beneath runs/visual-smoke. */
public final class HurricaneFireGameplaySmoke {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int START_DELAY_TICKS = 40;
    private static final int HYBRID_SAMPLE_TICKS = 70;
    private final String worldName = "arcanum-hurricane-fire-gameplay-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private final List<String> failures = new CopyOnWriteArrayList<>();
    private final List<Map<String, Object>> absorptionPath = new CopyOnWriteArrayList<>();
    private final Map<String, Object> observations = new LinkedHashMap<>();
    private volatile boolean safeDirectory, prepared, clientReady, done, finished;
    private boolean worldRequested, setupRequested;
    private Path directory;
    private ServerLevel level;
    private ServerPlayer player;
    private Husk target;
    private ItemStack book;
    private int ticks, stage, castEvents, hurricaneResolves;
    private int hybridCastTick = -1, windCastTick = -1, igniteCastTick = -1;
    private long spawnBaseline, absorbedBaseline;
    private double hybridManaBefore, hybridManaAfter, windManaBefore, windManaAfter,
            igniteManaBefore, igniteManaAfter, hybridCost, windCost, igniteCost, initialRadius = Double.NaN, maximumRadius,
            centerTravel, maximumFireTicks;
    private volatile int hybridFieldId = -1, windFieldId = -1, hybridProjectileId = -1;
    private int hybridSamples, crossedVolumeSamples, fireDamageEvents;
    private double fireDamage;
    private Vec3 firstHybridCenter;
    private EntityProjectileSpell absorbedProjectile;
    private volatile boolean hybridClientFire, absorptionClientFire, hybridTransportHidden;

    public HurricaneFireGameplaySmoke() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::spellCast);
        NeoForge.EVENT_BUS.addListener(this::effectResolved);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::beforeProjectileTick);
        NeoForge.EVENT_BUS.addListener(this::fireDamageObserved);
        LOGGER.info("AVB_HURRICANE_FIRE_GAMEPLAY_SMOKE_START: real Ars hybrid recipe and fire absorption");
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new IllegalStateException("Hurricane fire gameplay smoke timed out");
            if (!worldRequested && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
                if (!directory.endsWith(Path.of("runs", "visual-smoke")))
                    throw new IllegalStateException("Unsafe smoke directory: " + directory);
                safeDirectory = true;
                if (mc.screen instanceof AccessibilityOnboardingScreen onboarding) { onboarding.onClose(); return; }
                mc.options.pauseOnLostFocus = false;
                mc.options.hideGui = true;
                mc.options.renderDistance().set(6);
                mc.options.simulationDistance().set(6);
                mc.options.framerateLimit().set(60);
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
                worldRequested = true;
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.CREATIVE, false, Difficulty.NORMAL, true,
                                rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(21871421L, false, false),
                        registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
            }
            if (!setupRequested && mc.player != null && mc.level != null && mc.getSingleplayerServer() != null) {
                setupRequested = true;
                MinecraftServer server = mc.getSingleplayerServer();
                UUID playerId = mc.player.getUUID();
                server.execute(() -> prepare(server, playerId));
            }
            if (mc.player != null && mc.level != null) {
                clientReady = mc.screen == null;
                if (clientReady) mc.options.keyUse.setDown(false);
                if (hybridFieldId >= 0) hybridClientFire |= TornadoVisuals.fire(hybridFieldId, mc.level);
                if (windFieldId >= 0) absorptionClientFire |= TornadoVisuals.fire(windFieldId, mc.level);
                if (mc.level.getEntity(hybridProjectileId) instanceof EntityProjectileSpell projectile) {
                    var profile = VisualProfiles.forProjectile(projectile);
                    if (profile.isPresent()) {
                        SpellVisualKey action = SpellVisualKey.parse(profile.get().visualKey());
                        var renderer = mc.getEntityRenderDispatcher().getRenderer(projectile);
                        hybridTransportHidden |= action != null && action.action() == SpellVisualKey.Action.HURRICANE
                                && renderer instanceof ArcanumProjectileRenderer
                                && !renderer.shouldRender(projectile, null, 0, 0, 0);
                    }
                }
            }
            if (done) finish(mc);
        } catch (Throwable error) {
            fail(error.toString());
            done = true;
            finish(mc);
        }
    }

    private void prepare(MinecraftServer server, UUID playerId) {
        try {
            player = server.getPlayerList().getPlayer(playerId);
            if (!safeDirectory || player == null) throw new IllegalStateException("Missing isolated fixture player");
            level = player.serverLevel();
            observations.put("optionalPhysicsMods", Map.of("sable", ModList.get().isLoaded("sable"),
                    "aeronautics", ModList.get().isLoaded("aeronautics")));
            level.setDayTime(6000);
            for (int x = -8; x <= 8; x++) for (int z = -16; z <= 30; z++)
                level.setBlock(new BlockPos(x, 80, z), Blocks.STONE.defaultBlockState(), 3);
            ManaOrigins.get(server).set(player.getUUID(), new ManaOrigin(1500, 0x75B9FF,
                    GlyphSemantics.Element.ARCANE, true, ManaTier.NORMAL));
            target = EntityType.HUSK.create(level);
            if (target == null) throw new IllegalStateException("Husk fixture could not be created");
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0);
            target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.0);
            target.setHealth(100.0F);
            target.setNoAi(true);
            target.setPersistenceRequired();
            target.setPos(0.5, 81, 8.5);
            if (!level.addFreshEntity(target)) throw new IllegalStateException("Husk fixture could not be added");

            player.teleportTo(level, 0.5, 81, -8.5, 0, 0);
            player.setGameMode(GameType.SURVIVAL);
            player.getAbilities().invulnerable = true;
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            player.getInventory().selected = 0;
            book = new ItemStack(ItemsRegistry.ARCHMAGE_SPELLBOOK.asItem());
            player.setItemInHand(InteractionHand.MAIN_HAND, book);
            var mana = CapabilityRegistry.getMana(player);
            if (mana == null) throw new IllegalStateException("Ars mana capability is unavailable");
            mana.setBookTier(((SpellBook) book.getItem()).getTier().value);
            mana.setMaxMana(1500);
            mana.setMana(1100);
            mana.syncToClient(player);
            spawnBaseline = TornadoController.spawnedCount();
            absorbedBaseline = TornadoController.absorbedFireProjectiles();
            prepared = true;
            LOGGER.info("AVB_HURRICANE_FIRE_GAMEPLAY_SMOKE_PREPARED: mana={} target={}", mana.getCurrentMana(), target.getId());
        } catch (Throwable error) {
            fail(error.toString());
            prepared = true;
            done = true;
        }
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!prepared || done || finished || player == null || event.getServer() != player.getServer()) return;
        try {
            ticks++;
            if (!clientReady) return;
            if (stage == 0 && ticks >= START_DELAY_TICKS) castHybrid();
            if (stage == 1) sampleHybrid();
            if (stage == 2 && ticks >= windCastTick + 3) castWind();
            if (stage == 3 && ticks >= windCastTick + 36) castIgnite();
            if (stage == 4) sampleAbsorption();
        } catch (Throwable error) {
            fail(error.toString());
            done = true;
        }
    }

    private void castHybrid() {
        Spell spell = new Spell(MethodProjectile.INSTANCE, EffectHurricane.INSTANCE, EffectIgnite.INSTANCE);
        install(spell);
        SpellResolver resolver = resolver(spell);
        hybridCost = resolver.getResolveCost();
        hybridManaBefore = CapabilityRegistry.getMana(player).getCurrentMana();
        if (hybridManaBefore < hybridCost) throw new IllegalStateException("Fixture lacks mana for hybrid Ars cast");
        boolean cast = resolver.onCast(book, level);
        hybridManaAfter = CapabilityRegistry.getMana(player).getCurrentMana();
        require(cast, "Ars rejected MethodProjectile → Hurricane → Ignite");
        requireNear(hybridManaBefore - hybridManaAfter, hybridCost, "Hybrid cast did not pay exactly one Ars cost");
        List<EntityProjectileSpell> projectiles = projectilesContaining(EffectHurricane.INSTANCE);
        require(!projectiles.isEmpty(), "Hybrid Ars cast did not launch its real projectile");
        hybridProjectileId = projectiles.getFirst().getId();
        hybridCastTick = ticks;
        stage = 1;
        observations.put("hybridCast", Map.of("recipe", List.of("ars_nouveau:glyph_projectile",
                        "arcanum_visual_bridge:glyph_hurricane", "ars_nouveau:glyph_ignite"),
                "resolverAccepted", cast, "manaCost", hybridCost, "manaBefore", hybridManaBefore,
                "manaAfter", hybridManaAfter, "projectilesSpawned", projectiles.size(),
                "fieldsSpawnedImmediately", TornadoController.spawnedCount() - spawnBaseline));
        LOGGER.info("AVB_HURRICANE_FIRE_GAMEPLAY_SMOKE_CAST: hybrid cost={} projectiles={}", hybridCost, projectiles.size());
    }

    private void sampleHybrid() {
        List<TornadoController.Field> fields = TornadoController.activeFields(level);
        if (!fields.isEmpty()) {
            require(fields.size() == 1, "Hybrid cast created more than one hurricane field");
            TornadoController.Field field = fields.getFirst();
            require((field.elements() & (ElementalStyle.WIND | ElementalStyle.FIRE))
                    == (ElementalStyle.WIND | ElementalStyle.FIRE), "Hybrid hurricane did not retain wind plus fire elements");
            if (hybridFieldId < 0) {
                hybridFieldId = field.id();
                initialRadius = field.radius();
                firstHybridCenter = field.center();
            }
            require(field.id() == hybridFieldId, "Hybrid hurricane field identity changed during travel");
            hybridSamples++;
            maximumRadius = Math.max(maximumRadius, field.radius());
            centerTravel = Math.max(centerTravel, horizontalDistance(firstHybridCenter, field.center()));
            if (!field.caster().isAlive()) throw new IllegalStateException("Hybrid hurricane caster stopped being alive");
        }
        maximumFireTicks = Math.max(maximumFireTicks, target.getRemainingFireTicks());
        if (ticks < hybridCastTick + HYBRID_SAMPLE_TICKS) return;
        require(hybridFieldId >= 0 && hybridSamples >= 20, "Hybrid recipe did not produce a sustained moving field");
        require(TornadoController.spawnedCount() - spawnBaseline == 1,
                "Projectile → Hurricane → Ignite spawned a second field");
        require(maximumRadius > initialRadius + 0.8, "Hybrid hurricane did not grow while travelling");
        require(centerTravel > 4.0, "Hybrid hurricane did not advance away from its caster");
        require(maximumFireTicks > 0, "Fire hurricane never ignited a creature inside its moving field");
        require(fireDamageEvents > 0 && fireDamage > 0,
                "Fire hurricane did not produce actual vanilla fire damage on its target");
        require(hybridClientFire, "Client did not receive the fire layer on the same moving hurricane field");
        require(hybridTransportHidden, "Native Ars hybrid transport projectile was not hidden by the hurricane renderer");
        observations.put("hybridTransport", Map.of("nativeArsProjectileId", hybridProjectileId,
                "clientHurricaneAction", true, "shouldRenderFalse", hybridTransportHidden));
        observations.put("hybridField", Map.of("singleFieldId", hybridFieldId, "elements", fieldNames(
                        ElementalStyle.WIND | ElementalStyle.FIRE), "samples", hybridSamples,
                "initialRadius", initialRadius, "maximumRadius", maximumRadius,
                "horizontalTravel", centerTravel, "targetMaximumFireTicks", maximumFireTicks,
                "clientFireLayerOnSameId", hybridClientFire, "hurricaneResolveEventsByThen", hurricaneResolves));
        observations.put("hybridTargetFireDamage", Map.of("events", fireDamageEvents,
                "damage", fireDamage, "healthAfter", target.getHealth()));
        TornadoController.stop(player);
        require(TornadoController.activeFields(level).isEmpty(), "Hybrid field did not cleanly stop before absorption case");
        windCastTick = ticks;
        stage = 2;
    }

    private void castWind() {
        Spell spell = new Spell(MethodProjectile.INSTANCE, EffectHurricane.INSTANCE);
        install(spell);
        SpellResolver resolver = resolver(spell);
        windCost = resolver.getResolveCost();
        windManaBefore = CapabilityRegistry.getMana(player).getCurrentMana();
        require(windManaBefore >= windCost, "Fixture lacks mana for wind-only Ars cast");
        boolean cast = resolver.onCast(book, level);
        windManaAfter = CapabilityRegistry.getMana(player).getCurrentMana();
        require(cast, "Ars rejected wind-only projectile hurricane");
        requireNear(windManaBefore - windManaAfter, windCost, "Wind-only cast did not pay exactly one Ars cost");
        List<TornadoController.Field> fields = TornadoController.activeFields(level);
        require(fields.size() == 1, "Wind-only Ars cast did not create exactly one field");
        windFieldId = fields.getFirst().id();
        require((fields.getFirst().elements() & ElementalStyle.FIRE) == 0, "Wind-only field began with fire unexpectedly");
        windCastTick = ticks;
        stage = 3;
        observations.put("windCast", Map.of("resolverAccepted", cast, "manaCost", windCost,
                "manaBefore", windManaBefore, "manaAfter", windManaAfter, "fieldId", windFieldId));
    }

    private void castIgnite() {
        // Cast across a fully grown field from the side. A same-speed projectile
        // following five ticks behind a travelling hurricane does not overtake it.
        TornadoController.Field field = TornadoController.activeFields(level).getFirst();
        require(field.id() == windFieldId, "Missing original field before crosswind cast");
        player.teleportTo(level, field.center().x - 5.0, 81, field.center().z, -90, 0);
        Spell spell = new Spell(MethodProjectile.INSTANCE, EffectIgnite.INSTANCE);
        install(spell);
        SpellResolver resolver = resolver(spell);
        igniteCost = resolver.getResolveCost();
        igniteManaBefore = CapabilityRegistry.getMana(player).getCurrentMana();
        require(igniteManaBefore >= igniteCost, "Fixture lacks mana for Ars Ignite absorption cast");
        boolean cast = resolver.onCast(book, level);
        igniteManaAfter = CapabilityRegistry.getMana(player).getCurrentMana();
        require(cast, "Ars rejected Ignite projectile for hurricane absorption");
        requireNear(igniteManaBefore - igniteManaAfter, igniteCost, "Ignite absorption cast did not pay exactly one Ars cost");
        List<EntityProjectileSpell> projectiles = projectilesContaining(EffectIgnite.INSTANCE);
        require(!projectiles.isEmpty(), "Ars Ignite cast did not launch its real projectile");
        absorbedProjectile = projectiles.getFirst();
        igniteCastTick = ticks;
        stage = 4;
        observations.put("igniteAbsorptionCast", Map.of("resolverAccepted", cast, "manaCost", igniteCost,
                "manaBefore", igniteManaBefore, "manaAfter", igniteManaAfter, "projectileId", absorbedProjectile.getId()));
    }

    private void sampleAbsorption() {
        List<TornadoController.Field> fields = TornadoController.activeFields(level);
        require(fields.size() == 1, "A free Ignite projectile created or split the active hurricane");
        TornadoController.Field field = fields.getFirst();
        require(field.id() == windFieldId, "Fire absorption replaced the original wind hurricane field");
        if ((field.elements() & ElementalStyle.FIRE) != 0) {
            if (absorbedProjectile.isRemoved() && ticks >= igniteCastTick + 10) {
                require(absorptionClientFire, "Client did not receive the absorbed fire layer for the original field id");
                require(crossedVolumeSamples > 0,
                        "Ignite projectile did not actually sweep through the hurricane volume before absorption");
                require(TornadoController.absorbedFireProjectiles() - absorbedBaseline == 1,
                        "Expected exactly one successful server absorption, excluding ordinary projectile removal");
                require(TornadoController.spawnedCount() - spawnBaseline == 2,
                        "The hybrid and wind Ars casts did not each spawn one field; Ignite must spawn none");
                require(castEvents == 3, "Expected exactly three native Ars casts in the integration fixture");
                observations.put("fireAbsorption", Map.of("sameFieldId", field.id(),
                        "elementsAfterAbsorption", fieldNames(field.elements()), "projectileDiscardedIntoField", true,
                        "clientFireLayerOnOriginalId", absorptionClientFire,
                        "singleFieldDuringAbsorption", true, "ticksToAbsorb", ticks - igniteCastTick,
                        "absorbedProjectiles", TornadoController.absorbedFireProjectiles() - absorbedBaseline));
                observations.put("absorptionPath", absorptionPath);
                observations.put("castEvents", castEvents);
                observations.put("hurricaneResolveEvents", hurricaneResolves);
                observations.put("fieldsSpawnedByTwoHurricanes", TornadoController.spawnedCount() - spawnBaseline);
                done = true;
                LOGGER.info("AVB_HURRICANE_FIRE_GAMEPLAY_SMOKE_DONE: fields={} castEvents={}",
                        TornadoController.spawnedCount() - spawnBaseline, castEvents);
            }
        } else if (ticks > igniteCastTick + 20) {
            throw new IllegalStateException("Ars Ignite projectile did not charge the existing hurricane");
        }
    }

    private void install(Spell spell) {
        SpellCasterRegistry.from(book).setSpell(spell).saveToStack(book);
        player.setItemInHand(InteractionHand.MAIN_HAND, book);
        player.inventoryMenu.broadcastChanges();
    }

    private SpellResolver resolver(Spell spell) {
        Spell stored = SpellCasterRegistry.from(book).getSpell();
        if (stored.isEmpty() || !stored.unsafeList().equals(spell.unsafeList()))
            throw new IllegalStateException("SpellBook recipe changed before cast");
        return new SpellResolver(SpellContext.fromEntity(stored, player, book));
    }

    private List<EntityProjectileSpell> projectilesContaining(Object effect) {
        return level.getEntitiesOfClass(EntityProjectileSpell.class,
                player.getBoundingBox().inflate(48, 16, 48), projectile -> projectile.resolver() != null
                        && projectile.resolver().spell.unsafeList().contains(effect)
                        && projectile.getOwner() == player && !projectile.isRemoved());
    }

    private void spellCast(SpellCastEvent event) {
        if (player != null && event.getEntity() == player && !event.getWorld().isClientSide) castEvents++;
    }

    private void effectResolved(EffectResolveEvent.Post event) {
        if (player != null && event.shooter == player && !event.world.isClientSide
                && event.resolveEffect == EffectHurricane.INSTANCE) hurricaneResolves++;
    }

    private void beforeProjectileTick(EntityTickEvent.Pre event) {
        if (absorbedProjectile == null || event.getEntity() != absorbedProjectile
                || event.getEntity().level().isClientSide || done || finished) return;
        List<TornadoController.Field> fields = TornadoController.activeFields(level);
        if (fields.isEmpty()) return;
        TornadoController.Field field = fields.getFirst();
        Vec3 from = absorbedProjectile.position(), motion = absorbedProjectile.getDeltaMovement();
        Vec3 to = from.add(motion);
        boolean crosses = HurricaneFireRules.segmentCrossesColumn(from.x, from.y, from.z, to.x, to.y, to.z,
                field.center().x, field.center().y, field.center().z, field.radius(), field.height());
        if (crosses) crossedVolumeSamples++;
        if (absorptionPath.size() < 24) absorptionPath.add(Map.of("tick", ticks,
                "from", coordinates(from), "to", coordinates(to), "motion", coordinates(motion),
                "fieldId", field.id(), "center", coordinates(field.center()), "radius", field.radius(),
                "height", field.height(), "crossesVolume", crosses));
    }

    private void fireDamageObserved(LivingDamageEvent.Post event) {
        if (target != null && event.getEntity() == target && event.getSource().is(DamageTypeTags.IS_FIRE)) {
            fireDamageEvents++;
            fireDamage += event.getNewDamage();
        }
    }

    private static List<Double> coordinates(Vec3 vector) { return List.of(vector.x, vector.y, vector.z); }

    private static double horizontalDistance(Vec3 first, Vec3 second) {
        return Math.hypot(second.x - first.x, second.z - first.z);
    }

    private static List<String> fieldNames(int mask) {
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        if ((mask & ElementalStyle.WIND) != 0) names.add("WIND");
        if ((mask & ElementalStyle.FIRE) != 0) names.add("FIRE");
        return List.copyOf(names);
    }

    private void require(boolean condition, String message) { if (!condition) throw new IllegalStateException(message); }
    private void requireNear(double actual, double expected, String message) {
        if (!Double.isFinite(actual) || Math.abs(actual - expected) > 0.001)
            throw new IllegalStateException(message + " (actual=" + actual + ", expected=" + expected + ")");
    }

    private void fail(String message) {
        if (!failures.contains(message)) failures.add(message);
        LOGGER.error("AVB_HURRICANE_FIRE_GAMEPLAY_SMOKE_FAIL: {}", message);
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        if (mc.getSingleplayerServer() != null) mc.getSingleplayerServer().execute(() -> {
            if (player != null) TornadoController.stop(player);
            if (target != null) target.discard();
        });
        try {
            if (safeDirectory) {
                observations.put("manaPaid", Map.of("hybrid", hybridManaBefore - hybridManaAfter,
                        "wind", windManaBefore - windManaAfter, "ignite", igniteManaBefore - igniteManaAfter));
                observations.put("absorptionPath", absorptionPath);
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("status", done && failures.isEmpty() ? "PASS" : "FAIL");
                report.put("time", Instant.now().toString());
                report.put("game", "Minecraft 1.21.1 / NeoForge 21.1.257 isolated development client");
                report.put("world", worldName);
                report.put("scope", "Real Ars SpellBook MethodProjectile → glyph_hurricane → glyph_ignite cast; one advancing and growing elemental field; fire contact; second real Ars Ignite projectile absorbed by an existing wind field");
                report.put("fixture", "Fresh flat world under runs/visual-smoke; never opens or edits Minezinho saves");
                report.put("observations", observations);
                report.put("failures", failures);
                Files.writeString(directory.resolve("hurricane-fire-gameplay-smoke-report.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(report));
            }
        } catch (Throwable error) { LOGGER.error("Hurricane fire gameplay smoke report failed", error); }
        LOGGER.info("AVB_HURRICANE_FIRE_GAMEPLAY_SMOKE_RESULT: {}", failures.isEmpty() && done ? "PASS" : "FAIL");
        mc.stop();
    }
}
