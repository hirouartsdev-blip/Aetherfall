package dev.aetherfall.golems.dev;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.golem.GolemBody;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3d;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Random;
import java.util.stream.Collectors;

/**
 * Teste automático (só no ambiente de desenvolvimento, com -Daethergolems.autotest=true):
 * cria um mundo plano, desperta um golem e passa por todos os comandos, tirando prints.
 * O servidor dirige o roteiro e pede os prints; o cliente tira.
 */
public final class AutoTest {
    private AutoTest() {}

    private static final String WORLD = "golemtest";
    /** AG_KIND=nature testa o Golem da Natureza (árvores em volta). */
    private static final boolean SAVE_SPAM = "true".equals(System.getenv("AG_SAVE"));
    private static final boolean BLACKHOLE = "true".equals(System.getenv("AG_BLACKHOLE"));
    private static final boolean KNOCK = "true".equals(System.getenv("AG_KNOCK"));
    private static int saves;
    private static final boolean NATURE = "nature".equalsIgnoreCase(System.getenv("AG_KIND"));

    private static boolean worldCreated;
    private static ServerPlayer player;
    private static int serverTicks = -1;
    private static BlockPos spot;
    private static GolemCoreEntity golem;

    // pedidos do servidor para o cliente (mesma JVM)
    private static volatile String shotRequest;
    private static volatile boolean showGui;
    private static volatile boolean thirdPerson;
    private static volatile boolean quit;
    private static volatile boolean walkForward, jumping;
    private static final java.util.concurrent.atomic.AtomicInteger useClicks = new java.util.concurrent.atomic.AtomicInteger();

    private static int climbAt = -1;

    private enum Phase { SETUP, ASSEMBLE, READY, ATTACK, SLAM, CLIMB, RIDE, SLEEP, WAKE, DONE }
    private static Phase phase = Phase.SETUP;
    private static int phaseStart;
    private static LivingEntity victim;
    private static final java.util.List<LivingEntity> victims = new java.util.ArrayList<>();
    private static int victimIndex, shotsThisVictim;
    private static String lastAction = "";

    private static LivingEntity spawnVictim(ServerLevel level, EntityType<? extends Mob> type, Vec3 at, double hover) {
        Mob m = type.create(level);
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(at.x), (int) Math.floor(at.z));
        m.moveTo(at.x, gy + hover, at.z, 0, 0);
        m.setNoAi(true);
        if (hover > 0) m.setNoGravity(true);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
        m.setHealth(400);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        return m;
    }
    private static Vec3 camEye, camTarget;

    private static int stage;
    private static final java.util.Map<LivingEntity, Vec3> bystanders = new java.util.LinkedHashMap<>();
    private static boolean stageStarted, stageDone;
    private static int stageDoneAt = -1;

    /** {golpe, alvo, x, z, altura, reaproveita o alvo anterior} — x à esquerda do golem, z à frente. */
    private static Object[][] cachedStages;

    /** AG_STAGES=SMASH,STOMP,... roda só esses golpes (na ordem da lista completa). */
    private static Object[][] STAGES() {
        if (cachedStages != null) return cachedStages;
        Object[][] all = allStages();
        String only = System.getenv("AG_STAGES");
        if (only == null || only.isBlank()) return cachedStages = all;
        java.util.List<String> want = java.util.Arrays.asList(only.split(","));
        return cachedStages = java.util.Arrays.stream(all).filter(st -> want.contains((String) st[0])).toArray(Object[][]::new);
    }

    private static Object[][] allStages() {
        if (NATURE) return new Object[][] {
                {"GRAB_CLUB", EntityType.RAVAGER, -10.0, 12.0, 0.0, false},
                {"CLUB", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"CLUB", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"THROW_ROCK", EntityType.RAVAGER, 4.0, 34.0, 0.0, false},
                {"THROW_ARM", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"STOMP", EntityType.RAVAGER, -5.0, 7.0, 0.0, false},
        };
        return new Object[][] {
                {"SMASH", EntityType.RAVAGER, -10.0, 10.0, 0.0, false},
                {"HAMMER", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"STOMP", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"JAB", EntityType.GHAST, 16.0, 6.0, 5.5, false},
                {"JAB_WALL", EntityType.RAVAGER, 0.0, 9.0, 0.0, false},
                {"JAB_WALL", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"UPPERCUT", EntityType.GIANT, -4.0, -22.0, 0.0, false},
                {"SPIN", EntityType.HUSK, 0.0, 0.0, 0.0, false},
                {"THROW_ROCK", EntityType.RAVAGER, 4.0, 34.0, 0.0, false},
                {"THROW_ARM", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"GRAB_CLUB", EntityType.RAVAGER, -10.0, 12.0, 0.0, false},
                {"CLUB", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"CLUB", EntityType.RAVAGER, 0.0, 0.0, 0.0, true},
                {"THROW_ROCK", EntityType.RAVAGER, 4.0, 34.0, 0.0, false},
        };
    }

    private static final java.util.List<BlockPos> wall = new java.util.ArrayList<>();

    /** Uma parede na frente do golem: terra à esquerda, pedra no meio, tábuas à direita, uma faixa de ferro. */
    private static void buildWall(ServerLevel level) {
        wall.clear();
        Vec3 base = golemLocal(0, 0, 5);
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(base.x), (int) Math.floor(base.z));
        for (int i = -9; i <= 9; i++)
            for (int y = 0; y < 14; y++) {
                Vec3 v = golemLocal(i, 0, 5);
                BlockPos bp = new BlockPos((int) Math.floor(v.x), gy + y, (int) Math.floor(v.z));
                var st = y == 9 ? Blocks.IRON_BLOCK : i < -3 ? Blocks.DIRT : i <= 3 ? Blocks.STONE : Blocks.OAK_PLANKS;
                level.setBlock(bp, st.defaultBlockState(), 3);
                wall.add(bp);
            }
        AetherGolems.LOGGER.info("[AutoTest] parede: {} blocos", wall.size());
    }

    private static void logWall(ServerLevel level) {
        if (wall.isEmpty()) return;
        java.util.Map<String, Integer> left = new java.util.TreeMap<>();
        for (BlockPos bp : wall) {
            var st = level.getBlockState(bp);
            left.merge(st.isAir() ? "quebrado" : st.getBlock().getName().getString(), 1, Integer::sum);
        }
        AetherGolems.LOGGER.info("[AutoTest] parede depois: {}", left);
    }

    @SuppressWarnings("unchecked")
    private static void startStage(ServerLevel level) {
        Object[] st = STAGES()[stage];
        String move = (String) st[0];
        boolean reuse = (Boolean) st[5];
        if (!reuse || victim == null || !victim.isAlive()) {
            victims.forEach(v -> v.discard());
            victims.clear();
            if (move.equals("SPIN")) {
                // cercado: quatro mortos-vivos em volta
                for (int i = 0; i < 4; i++) {
                    double ang = i * Math.PI / 2 + 0.4;
                    victims.add(spawnVictim(level, EntityType.HUSK, golemLocal(Math.cos(ang) * 7, 0, Math.sin(ang) * 7), 0));
                }
            } else {
                victims.add(spawnVictim(level, (EntityType<? extends Mob>) st[1], golemLocal((Double) st[2], 0, (Double) st[3]), (Double) st[4]));
            }
            victim = victims.get(0);
        }
        bystanders.clear();
        if (move.equals("SMASH") || move.equals("CLUB")) {
            // porcos perto do alvo (fora do golpe) para ver o tranco do impacto
            // perto de onde o golpe cai (entre o golem e o alvo), fora do raio do dano
            for (int k = 0; k < 8; k++) {
                double[] o = {Math.cos(k * Math.PI / 4) * 6.5, Math.sin(k * Math.PI / 4) * 6.5};
                Vec3 v = golemLocal((Double) st[2] + o[0], 0, (Double) st[3] + o[1]);
                if (reuse && victim != null) v = victim.position().add(o[0], 0, o[1]);
                LivingEntity pig = spawnVictim(level, EntityType.PIG, v, 0);
                // com IA (senão o jogo não move nem com empurrão), mas sem andar sozinho
                ((Mob) pig).setNoAi(false);
                pig.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
                victims.add(pig);
                bystanders.put(pig, pig.position());
            }
        }
        if (move.equals("GRAB_CLUB")) {
            // uma árvore do lado do golem para ele arrancar
            Vec3 tp = golemLocal(-7, 0, 5);
            int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(tp.x), (int) Math.floor(tp.z));
            plantTree(level, BlockPos.containing(tp.x, gy, tp.z));
        }
        if (move.equals("JAB_WALL") && !reuse) buildWall(level);
        golem.brain().debugForce(move.equals("JAB_WALL") ? "JAB" : move);
        stageStarted = stageDone = false;
        stageDoneAt = -1;
        shotsThisVictim = 0;
        lastAction = "";
        look(player.getEyePosition(), victim.position().add(0, victim.getBbHeight() / 2, 0));
        if (stage == 0) cast(level, AetherGolems.COMMAND_ATTACK.get());
        else golem.brain().attack(victim); // o mesmo que a magia faz
        AetherGolems.LOGGER.info("[AutoTest] etapa {} golpe {} alvo {}", stage, move, victim.getType().getDescriptionId());
    }

    /** Uma árvore simples: tronco de 7 e copa de folhas. */
    private static void plantTree(ServerLevel level, BlockPos base) {
        boolean dt = dev.aetherfall.golems.compat.DynamicTreesCompat.loaded();
        for (int y = 0; y < 7; y++) {
            BlockState b = dt ? dev.aetherfall.golems.compat.DynamicTreesCompat.branch("oak", 8 - y / 2) : null;
            level.setBlock(base.above(y), b != null ? b : Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (dt) net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("dynamictrees", "rooty_dirt"))
                .ifPresent(r -> level.setBlock(base.below(), r.defaultBlockState(), Block.UPDATE_CLIENTS));
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 4; dy <= 8; dy++) {
            if (dx * dx + dz * dz + (dy - 6) * (dy - 6) > 6) continue;
            BlockPos p = base.offset(dx, dy, dz);
            if (level.getBlockState(p).isAir()) level.setBlock(p, Blocks.OAK_LEAVES.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true), Block.UPDATE_ALL);
        }
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(AutoTest::onScreen);
        NeoForge.EVENT_BUS.addListener(AutoTest::onLogin);
        NeoForge.EVENT_BUS.addListener(AutoTest::onServerTick);
        NeoForge.EVENT_BUS.addListener(AutoTest::onClientTick);
        AetherGolems.LOGGER.info("[AutoTest] ativo");
    }

    // ------------------------------------------------------------------ cliente

    private static void onScreen(ScreenEvent.Init.Post event) {
        // primeira vez numa pasta nova: o jogo abre a tela de acessibilidade antes do menu; pula direto para o menu
        if (event.getScreen() instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            Minecraft.getInstance().setScreen(new TitleScreen());
            return;
        }
        if (worldCreated || !(event.getScreen() instanceof TitleScreen)) return;
        worldCreated = true;
        Minecraft mc = Minecraft.getInstance();
        Path dir = mc.gameDirectory.toPath().resolve("saves").resolve(WORLD);
        try {
            if (Files.exists(dir)) {
                try (var walk = Files.walk(dir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                }
            }
        } catch (IOException e) {
            AetherGolems.LOGGER.error("[AutoTest] não consegui apagar o mundo antigo", e);
        }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1234L, false, false),
                ra -> ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                event.getScreen());
    }

    private static int clientTicks;

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (clientTicks++ == 0) mc.options.renderDistance().set(8);
        mc.options.hideGui = !showGui;
        net.minecraft.client.KeyMapping.set(mc.options.keyUp.getKey(), walkForward);
        if (useClicks.get() > 0 && clientTicks % 4 == 0) {
            useClicks.decrementAndGet();
            AetherGolems.LOGGER.info("[AutoTest] clique de usar: mira={} {}", mc.hitResult == null ? "nada" : mc.hitResult.getType(),
                    mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b ? b.getBlockPos() + " " + b.getDirection() + " " + mc.level.getBlockState(b.getBlockPos()) : "");
            if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult b && mc.gameMode != null) {
                var r = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, b);
                if (r.shouldSwing()) mc.player.swing(InteractionHand.MAIN_HAND);
                AetherGolems.LOGGER.info("[AutoTest] usar no bloco: item={} resultado={} bloco depois={}", mc.player.getMainHandItem(), r,
                        mc.level.getBlockState(b.getBlockPos().relative(b.getDirection())));
            }
        }
        net.minecraft.client.KeyMapping.set(mc.options.keyJump.getKey(), jumping && clientTicks % 8 < 3);
        CameraType want = thirdPerson ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON;
        if (mc.options.getCameraType() != want) mc.options.setCameraType(want);
        if (clientTicks == 200 || clientTicks == 2000) {
            // a roda do cliente: as magias de comando devem estar lá
            var mgr = new SpellSelectionManager(mc.player);
            AetherGolems.LOGGER.info("[AutoTest] roda (cliente): {}", mgr.getAllSpells().stream()
                    .map(o -> o.spellData.getSpell().getSpellId() + "@" + o.slot + "#" + o.slotIndex).collect(Collectors.joining(", ")));
        }
        String s = shotRequest;
        if (s != null) {
            shotRequest = null;
            Screenshot.grab(mc.gameDirectory, s + ".png", mc.getMainRenderTarget(),
                    msg -> AetherGolems.LOGGER.info("[AutoTest] print {}", msg.getString()));
        }
        if (quit) {
            AetherGolems.LOGGER.info("[AutoTest] fim");
            mc.stop();
        }
    }

    // ------------------------------------------------------------------ servidor

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            player = sp;
            serverTicks = 0;
        }
    }

    private static void shot(String name) {
        shotRequest = name;
        AetherGolems.LOGGER.info("[AutoTest] pedindo print {} (fase {}, t={})", name, phase, serverTicks);
    }

    private static void go(Phase p) {
        phase = p;
        phaseStart = serverTicks;
        AetherGolems.LOGGER.info("[AutoTest] fase {} t={}", p, serverTicks);
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (player == null || serverTicks < 0 || phase == Phase.DONE) return;
        serverTicks++;
        ServerLevel level = player.serverLevel();
        int t = serverTicks - phaseStart;

        if (serverTicks % 100 == 0 && golem != null) log();
        if (SAVE_SPAM && serverTicks % 7 == 0) {
            level.save(null, false, false); // salva sem parar: o crash "Body has been removed" vinha daqui
            saves++;
            if (saves % 50 == 0) AetherGolems.LOGGER.info("[AutoTest] salvamentos feitos: {}", saves);
        }

        switch (phase) {
            case SETUP -> {
                if (serverTicks == 5) {
                    level.setDayTime(6000);
                    level.setWeatherParameters(6000, 0, false, false);
                    BlockPos s0 = level.getSharedSpawnPos();
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, s0.getX(), s0.getZ());
                    spot = new BlockPos(s0.getX(), y, s0.getZ());
                    if (!NATURE) scatterMaterials(level, spot);
                    GolemConfig.MAX_FLYING_BLOCKS.set(56); // montagem mais rápida no teste
                    player.setItemInHand(InteractionHand.MAIN_HAND, golemStaff());
                    look(Vec3.atBottomCenterOf(spot).add(0, 0, -20), Vec3.atBottomCenterOf(spot));
                }
                if (serverTicks > 5) look(camEye, camTarget);
                if (serverTicks == 60) {
                    look(Vec3.atBottomCenterOf(spot).add(0, 2, -14), Vec3.atBottomCenterOf(spot));
                    player.getInventory().add(new ItemStack(NATURE ? AetherGolems.ANCIENT_SEED.get() : Items.TOTEM_OF_UNDYING));
                    chargeSummon(level, NATURE ? AetherGolems.AWAKEN_NATURE_GOLEM.get() : AetherGolems.AWAKEN_GOLEM.get());
                    golem = level.getEntitiesOfClass(GolemCoreEntity.class, new AABB(spot).inflate(40)).stream().findFirst().orElse(null);
                    AetherGolems.LOGGER.info("[AutoTest] golem criado: {}", golem != null);
                    if (golem == null) { finish(); return; }
                    go(Phase.ASSEMBLE);
                }
            }
            case ASSEMBLE -> {
                if (NATURE) {
                    orbit(level, 0.004, 19, 4);
                    if (t % 30 == 10 && t <= 400) shot(String.format("n01-brotando-%03d", t));
                } else {
                    orbit(level, 0.0, 22, 9);
                    if (t % 120 == 60 && t <= 1900) shot(String.format("01-nascendo-%04d", t));
                }
                if (BLACKHOLE && !NATURE) {
                    if (t == 30) {
                        var bh = new io.redspace.ironsspellbooks.entity.spells.black_hole.BlackHole(level, player);
                        bh.setRadius(6f);
                        bh.setDamage(2f);
                        bh.setDuration(400);
                        Vector3d r0 = body().root();
                        bh.moveTo(r0.x, r0.y - 4, r0.z);
                        level.addFreshEntity(bh);
                        AetherGolems.LOGGER.info("[AutoTest] buraco negro lançado no golem se formando");
                    }
                    if (t >= 30 && t <= 500 && t % 20 == 0) {
                        long nanos = level.getServer().getAverageTickTimeNanos();
                        int subs = dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(level).getAllSubLevels().size();
                        AetherGolems.LOGGER.info("[AutoTest] buraco negro t={} mspt={} sub-levels={} voando={} estado={}",
                                t, String.format("%.1f", nanos / 1e6), subs, body().flyingCount(), body().state());
                    }
                    if (t == 60 || t == 150 || t == 300) shot(String.format("15-buraco-negro-%03d", t));
                }
                if (body().state() == GolemBody.State.ACTIVE && (!BLACKHOLE || t > 500)) go(Phase.READY);
                if (t > 4000) finish();
            }
            case READY -> {
                Vector3d r = body().root();
                frontCam(level, 20, 6);
                if (t == 10 || t == 40 || t == 70 || t == 100) shot(String.format("02-levantando-%03d", t));
                if (t == 130) shot("03-pronto");
                if (NATURE && t == 60) { orbitAngle = 0; }
                if (NATURE && t > 60 && t < 300) {
                    orbit(level, 0.012, 21, 5);
                    if (t == 100) shot("n04-volta");
                    if (t == 180) shot("n05-volta");
                    if (t == 260) shot("n06-volta");
                    return;
                }
                if ("true".equals(System.getenv("AG_REFORM")) && !NATURE) {
                    if (t == 140) {
                        Vector3d fwd = dev.aetherfall.golems.physics.GolemMath.yaw(body().yaw()).transform(new Vector3d(0, 0, 6));
                        body().reformAt(level, new Vector3d(r).add(fwd));
                    }
                    if (t == 150 || t == 170 || t == 200 || t == 260) shot(String.format("14-remonta-%03d", t));
                    if (t < 300 || body().state() != GolemBody.State.ACTIVE) { if (t > 1500) finish(); return; }
                }
                if (KNOCK && !NATURE) {
                    if (t == 135) { body().debugKnockDown(level); AetherGolems.LOGGER.info("[AutoTest] derrubando o golem"); }
                    if (t > 135 && t % 20 == 0) AetherGolems.LOGGER.info("[AutoTest] queda t={} de pé={} {} | {}", t, body().isStanding(), body().debugTorso(), body().debugErrors());
                    if (t == 160 || t == 200 || t == 260 || t == 330 || t == 420 || t == 520) shot(String.format("13-queda-%03d", t));
                    if (t < 560) return;
                }
                if (t == 300 || (!NATURE && t == (KNOCK ? 560 : "true".equals(System.getenv("AG_REFORM")) ? t : 140))) {
                    stage = 0;
                    startStage(level);
                    go(Phase.ATTACK);
                }
            }
            case ATTACK -> {
                // câmera de lado acompanhando o golem e o alvo
                Vector3d r = body().root();
                double dist = Math.sqrt(victim.distanceToSqr(r.x, victim.getY(), r.z));
                Vec3 mid = new Vec3((r.x + victim.getX()) / 2, r.y - 5, (r.z + victim.getZ()) / 2);
                String stName = (String) STAGES()[stage][0];
                boolean close = stName.equals("SMASH") || stName.equals("STOMP") || stName.equals("JAB_WALL");
                Vec3 side = sideOf(new Vec3(r.x, 0, r.z), victim.position(), close ? 15 : Math.max(20, dist * 0.9));
                look(mid.add(side).add(0, 3, 0), mid);
                String act = golem.brain().actionName();
                if (!act.equals(lastAction)) {
                    AetherGolems.LOGGER.info("[AutoTest] golpe {} (alvo {} vida={})", act, victim.getType().getDescriptionId(), victim.getHealth());
                    if (act.equals("NONE") && stageStarted) { stageDone = true; golem.brain().stop(); }
                    if (!act.equals("NONE")) stageStarted = true;
                    lastAction = act;
                }
                if (!act.equals("NONE") && t % 7 == 0) AetherGolems.LOGGER.info("[AutoTest] erro {} t={}: {}", act, t, body().debugErrors());
                if (!act.equals("NONE") && t % 4 == 0 && !wall.isEmpty() && STAGES()[stage][0].equals("JAB_WALL")) {
                    for (boolean lf : new boolean[] {true, false}) {
                        var f = body().fistWorld(level, lf);
                        if (f == null) continue;
                        double best = 1e9;
                        BlockPos near = null;
                        for (BlockPos bp : wall) {
                            double d = Vec3.atCenterOf(bp).distanceTo(new Vec3(f.x, f.y, f.z));
                            if (d < best) { best = d; near = bp; }
                        }
                        AetherGolems.LOGGER.info("[AutoTest] punho {} t={} em {} parede mais perto {} a {}", lf ? "esq" : "dir", t,
                                String.format("(%.1f %.1f %.1f)", f.x, f.y, f.z), near, String.format("%.1f", best));
                    }
                }
                if (!act.equals("NONE") && t % 7 == 0 && shotsThisVictim < 16) {
                    shot(String.format("%s%02d-%s-%03d", NATURE ? "n" : "", stage + 4, act.toLowerCase(), t));
                    shotsThisVictim++;
                }
                // depois do golpe espera um pouco (o projétil voa, o braço volta a crescer)
                if (stageDone && stageDoneAt < 0) stageDoneAt = t;
                boolean over = (stageDoneAt >= 0 && t > stageDoneAt + 40) || t > 700;
                if (stageDoneAt >= 0 && t == stageDoneAt + 30) shot(String.format("%s%02d-depois", NATURE ? "n" : "", stage + 4));
                if (over) {
                    AetherGolems.LOGGER.info("[AutoTest] ataque terminou t={} golpe={} alvo={} vivo={} vida={}", t, STAGES()[stage][0],
                            victim.getType().getDescriptionId(), victim.isAlive(), victim.getHealth());
                    if (STAGES()[stage][0].equals("JAB_WALL")) logWall(level);
                    bystanders.forEach((e, p0) -> AetherGolems.LOGGER.info("[AutoTest] tranco: porco andou {} blocos (vida {})",
                            String.format("%.1f", Math.hypot(e.getX() - p0.x, e.getZ() - p0.z)), e.getHealth()));
                    stage++;
                    if (stage >= STAGES().length) {
                        golem.brain().debugForce(null);
                        victims.forEach(v -> v.discard());
                        victims.clear();
                        golem.brain().stop();
                        go(Phase.SLAM);
                        return;
                    }
                    startStage(level);
                    phaseStart = serverTicks;
                }
            }
            case SLAM -> {
                if (t == 20) {
                    // mira no chão à frente do golem
                    Vec3 ground = golemLocal(0, 0, 14);
                    look(ground.add(14, 10, 4), ground.add(0, -10.5, 0));
                    cast(level, AetherGolems.COMMAND_ATTACK.get());
                    AetherGolems.LOGGER.info("[AutoTest] modo do cérebro após mirar no chão: {}", golem.brain().mode());
                }
                if (t > 20) {
                    frontSideCam(level);
                    if (t % 12 == 0 && t <= 420) shot(String.format("06-golpe-%03d", t));
                    if (golem.brain().mode() != dev.aetherfall.golems.golem.GolemBrain.Mode.SLAM || t > 600) {
                        if (NATURE) go(Phase.WAKE); else go(Phase.CLIMB);
                    }
                }
            }
            case CLIMB -> {
                // Sem novo golpe a raiz está parada; manda golpear de novo e sobe no braço durante o apoio
                if (t == 1) golem.brain().slam(new Vec3(golemLocal(0, 0, 12).x, spot.getY(), golemLocal(0, 0, 12).z));
                if (climbAt < 0 && golem.brain().slamHolding()) climbAt = t;
                if (climbAt < 0) frontSideCam(level);
                if (climbAt > 0 && t == climbAt + 5) shot("07-ajoelhado");
                if (climbAt > 0 && t == climbAt + 8) {
                    Vector3d fist = body().fistWorld(level, true);
                    if (fist != null) {
                        player.getAbilities().flying = false;
                        player.onUpdateAbilities();
                        thirdPerson = true;
                        Vector3d r = body().root();
                        Vec3 toRoot = new Vec3(r.x - fist.x, 0, r.z - fist.z).normalize();
                        float yaw = (float) Math.toDegrees(Math.atan2(-toRoot.x, toRoot.z));
                        player.connection.teleport(fist.x, fist.y + 1.2, fist.z, yaw, 20);
                    }
                }
                if (climbAt > 0 && t == climbAt + 20) shot("08-subindo-no-braco");
                if (climbAt > 0 && t == climbAt + 40) shot("08-subindo-no-braco-2");
                if (climbAt > 0 && t == climbAt + 80) shot("08-levantando");
                if ((climbAt > 0 && t == climbAt + 150) || t > 900) {
                    thirdPerson = false;
                    go(Phase.RIDE);
                }
            }
            case RIDE -> {
                if (t == 20) {
                    // sobe no ombro esquerdo
                    Vec3 shoulder = golemLocal(6, 6.5, 0);
                    player.getAbilities().flying = false;
                    player.onUpdateAbilities();
                    player.connection.teleport(shoulder.x, shoulder.y + 0.2, shoulder.z, body().yaw(), 25);
                }
                // em pé no ombro, coloca blocos em cima do golem (botão de usar de verdade, como numa nave do Create)
                if (t == 28) {
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.MOSSY_STONE_BRICKS, 16));
                    float yaw = body().yaw() - 60;
                    player.connection.teleport(player.getX(), player.getY(), player.getZ(), yaw, 62);
                    thirdPerson = true;
                }
                if (t == 34) useClicks.set(3); // pelo botão do cliente (mira de verdade)
                if (t == 48) {
                    // e direto pelo servidor, na cabeça e no outro ombro (onde o jogador não está em pé)
                    for (var pt : new dev.aetherfall.golems.golem.GolemBlueprint.Part[] {dev.aetherfall.golems.golem.GolemBlueprint.Part.HEAD, dev.aetherfall.golems.golem.GolemBlueprint.Part.UPPER_ARM_RIGHT, dev.aetherfall.golems.golem.GolemBlueprint.Part.FOREARM_LEFT}) {
                        var hit = body().topFace(level, pt);
                        if (hit == null) continue;
                        var r = player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                        AetherGolems.LOGGER.info("[AutoTest] bloco em {} ({}): {} -> {}", pt, hit.getBlockPos(), r,
                                level.getBlockState(hit.getBlockPos().above()));
                    }
                }
                if (t == 56) {
                    AetherGolems.LOGGER.info("[AutoTest] blocos que o jogador colocou no golem: {}", body().countPlayerBlocks(level));
                    shot("09a-blocos-colocados");
                    player.setItemInHand(InteractionHand.MAIN_HAND, golemStaff());
                }
                if (t == 60) {
                    thirdPerson = true;
                    showGui = true;
                    // aponta o cajado para a frente do golem (girando um pouco) e conjura Andar
                    float yaw = body().yaw() + 35;
                    player.connection.teleport(player.getX(), player.getY(), player.getZ(), yaw, 10);
                    player.setYRot(yaw);
                    player.setXRot(10);
                    player.setYHeadRot(yaw);
                    cast(level, AetherGolems.COMMAND_WALK.get());
                    AetherGolems.LOGGER.info("[AutoTest] modo após Andar: {} (jogador em y={} raiz y={})",
                            golem.brain().mode(), player.getY(), body().root().y);
                }
                if (t == 70) shot("09-roda-de-magias");
                if (t == 75) showGui = false;
                if (t > 60 && t % 50 == 0 && t <= 180) shot(String.format("10-andando-montado-%03d", t));
                // em pé em cima do golem, sem montar: atravessa de um ombro ao outro passando pela cabeça enquanto ele anda
                if (t == 190) {
                    Vec3 sh = golemLocal(0, 10.5, 0); // em cima da cabeça
                    float yaw = body().yaw() + 90; // de frente para o outro ombro
                    player.connection.teleport(sh.x, sh.y + 0.3, sh.z, yaw, 15);
                    player.setYRot(yaw);
                    player.setYHeadRot(yaw);
                }
                if (t == 200) { walkForward = true; jumping = false; }
                if (t >= 190 && t <= 290 && t % 10 == 0) {
                    Vector3d rr = body().root();
                    AetherGolems.LOGGER.info("[AutoTest] em cima: jogador y={} (pés), raiz y={}, no chão={}, longe da raiz={}",
                            String.format("%.2f", player.getY()), String.format("%.2f", rr.y), player.onGround(),
                            String.format("%.2f", Math.sqrt(player.distanceToSqr(rr.x, player.getY(), rr.z))));
                }
                if (t >= 205 && t <= 260 && t % 9 == 0) shot(String.format("10b-em-cima-%03d", t));
                if (t == 214) { walkForward = false; jumping = false; } // desce da cabeça para o ombro direito e para
                if (t == 290) AetherGolems.LOGGER.info("[AutoTest] blocos do jogador depois de andar: {}", body().countPlayerBlocks(level));
                if (t == 300) {
                    thirdPerson = false;
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                }
                if (t > 300) frontSideCam(level);
                if (t == 420) shot("11-andando");
                if (t == 440) go(Phase.SLEEP);
            }
            case SLEEP -> {
                frontSideCam(level);
                if (t == 1) {
                    look(player.getEyePosition(), player.getEyePosition().add(0, 5, 0)); // sem mirar: todos
                    cast(level, AetherGolems.COMMAND_SLEEP.get());
                    AetherGolems.LOGGER.info("[AutoTest] estado após Dormir: {} mana={}", body().state(), golem.getMana());
                }
                if (t == 60) shot("12-dormindo");
                if (t == 160) shot("13-dormindo");
                if (t == 300) {
                    AetherGolems.LOGGER.info("[AutoTest] mana depois de 15 s dormindo: {}", golem.getMana());
                    look(player.getEyePosition(), player.getEyePosition().add(0, 5, 0));
                    cast(level, AetherGolems.COMMAND_SLEEP.get());
                    AetherGolems.LOGGER.info("[AutoTest] estado após Acordar: {}", body().state());
                    go(Phase.WAKE);
                }
            }
            case WAKE -> {
                frontSideCam(level);
                if (NATURE) {
                    if (t == 2) {
                        golem.addMana(-golem.getMana() + 0.5f); // o tempo acaba
                        AetherGolems.LOGGER.info("[AutoTest] tempo do golem da natureza acabou");
                    }
                    if (t == 30) shot("n07-virando-folhas");
                    if (t == 80) shot("n08-virando-folhas");
                    if (t == 160) shot("n09-acabou");
                    if (t == 240) {
                        BlockPos c = BlockPos.containing(centre());
                        long wood = BlockPos.betweenClosedStream(c.offset(-15, -12, -15), c.offset(15, 10, 15))
                                .filter(q -> level.getBlockState(q).is(net.minecraft.tags.BlockTags.LOGS)).count();
                        AetherGolems.LOGGER.info("[AutoTest] toras que sobraram no mundo: {}", wood);
                        go(Phase.DONE);
                        finishLater = 20;
                    }
                    return;
                }
                if (t == 60) shot("14-acordando");
                if (t == 200) shot("15-acordando");
                if (body().state() == GolemBody.State.ACTIVE && t > 220) {
                    frontCam(level, 20, 6);
                    shot("16-acordado");
                    go(Phase.DONE);
                    finishLater = 40;
                }
                if (t > 3000) finish();
            }
            default -> {}
        }
    }

    private static int finishLater = -1;

    static {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
            if (finishLater > 0 && --finishLater == 0) finish();
        });
    }

    private static void finish() {
        if (golem != null) log();
        phase = Phase.DONE;
        quit = true;
        FeatureTest.exitWatchdog();
    }

    private static GolemBody body() { return golem.getBody(); }

    private static void log() {
        GolemBody b = golem.getBody();
        AetherGolems.LOGGER.info("[AutoTest] t={} fase={} mana={}/{} estado={} modo={} blocos={} voando={} raiz={} yaw={} | {}",
                serverTicks, phase, (int) golem.getMana(), (int) golem.getMaxMana(), b == null ? "-" : b.state(),
                golem.brain().mode(), b == null ? 0 : b.blockCount(), b == null ? 0 : b.flyingCount(),
                b == null ? "-" : String.format("%.1f,%.1f,%.1f", b.root().x, b.root().y, b.root().z),
                b == null ? 0 : (int) b.yaw(), b == null ? "" : b.debugParts());
    }

    private static void cast(ServerLevel level, AbstractSpell spell) {
        MagicData md = MagicData.getPlayerMagicData(player);
        boolean ok = spell.checkPreCastConditions(level, 1, player, md);
        AetherGolems.LOGGER.info("[AutoTest] conjurando {}: pré-condições {}", spell.getSpellId(), ok);
        if (ok) spell.onCast(level, 1, player, CastSource.SPELLBOOK, md);
        md.resetAdditionalCastData();
    }

    /** Um cajado com Despertar Golem, para a roda de magias (e as de comando) aparecerem. */
    private static ItemStack golemStaff() {
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "graybeard_staff")).orElse(Items.STICK);
        ItemStack stack = new ItemStack(item);
        ISpellContainerMutable c = ISpellContainer.create(4, true, false).mutableCopy();
        c.addSpell(AetherGolems.AWAKEN_GOLEM.get(), 1, true);
        ISpellContainer.set(stack, c.toImmutable());
        return stack;
    }

    // ------------------------------------------------------------------ câmera

    /**
     * Invocação carregada como o jogador faria segurando o botão: um pulso de carga por meio segundo (AG_PULSES,
     * padrão 12 = segurou até o fim) no nível 3 (o tamanho do golem grande), e depois "solta".
     */
    private static void chargeSummon(ServerLevel level, io.redspace.ironsspellbooks.api.spells.AbstractSpell spell) {
        int pulses = System.getenv("AG_PULSES") != null ? Integer.parseInt(System.getenv("AG_PULSES")) : 12;
        io.redspace.ironsspellbooks.api.magic.MagicData md = io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player);
        for (int i = 0; i < pulses; i++) spell.onCast(level, 3, player, io.redspace.ironsspellbooks.api.spells.CastSource.SPELLBOOK, md);
        spell.onServerCastComplete(level, 3, player, md, true);
        AetherGolems.LOGGER.info("[teste] invocação carregada com {} pulsos", pulses);
    }

    private static void look(Vec3 eye, Vec3 target) {
        camEye = eye;
        camTarget = target;
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        Vec3 d = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        player.connection.teleport(eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
        player.setDeltaMovement(Vec3.ZERO);
    }

    /** Ponto no espaço do golem (x esquerda, z frente), com y relativo ao chão sob a raiz. */
    private static Vec3 golemLocal(double x, double y, double z) {
        Vector3d r = body().root();
        Vector3d p = dev.aetherfall.golems.physics.GolemMath.yaw(body().yaw()).transform(new Vector3d(x, 0, z));
        return new Vec3(r.x + p.x, r.y + y, r.z + p.z);
    }

    private static Vec3 centre() {
        Vector3d r = body().root();
        return new Vec3(r.x, r.y - 3, r.z);
    }

    private static double orbitAngle;

    private static void orbit(ServerLevel level, double speed, double dist, double height) {
        orbitAngle += speed;
        Vec3 c = centre();
        Vec3 eye = c.add(Math.sin(0.6 + orbitAngle) * dist, height, -Math.cos(0.6 + orbitAngle) * dist);
        look(eye, c.add(0, 1, 0));
    }

    private static void frontCam(ServerLevel level, double dist, double height) {
        Vec3 c = centre();
        look(golemLocal(-8, 0, dist).add(0, height - 3, 0), c.add(0, 1, 0));
    }

    private static void frontSideCam(ServerLevel level) {
        Vec3 c = centre();
        look(golemLocal(-12, 0, 12).add(0, 1, 0), c.add(0, -1, 0));
    }

    private static Vec3 sideOf(Vec3 a, Vec3 b, double dist) {
        Vec3 d = b.subtract(a).multiply(1, 0, 1).normalize();
        return new Vec3(-d.z, 0, d.x).scale(dist);
    }

    // ------------------------------------------------------------------ cenário

    /** Uma clareira com árvores grandes em volta, troncos caídos e terra com raízes. */
    private static void plantForest(ServerLevel level, BlockPos spot) {
        Random rnd = new Random(7);
        var features = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        var kinds = new net.minecraft.resources.ResourceKey[]{
                net.minecraft.data.worldgen.features.TreeFeatures.FANCY_OAK, net.minecraft.data.worldgen.features.TreeFeatures.OAK,
                net.minecraft.data.worldgen.features.TreeFeatures.BIRCH, net.minecraft.data.worldgen.features.TreeFeatures.DARK_OAK,
                net.minecraft.data.worldgen.features.TreeFeatures.SPRUCE};
        for (int i = 0; i < 14; i++) {
            double a = i * Math.PI * 2 / 14 + rnd.nextDouble() * 0.3;
            double r = 8 + rnd.nextDouble() * 5;
            BlockPos p = spot.offset((int) (Math.cos(a) * r), 0, (int) (Math.sin(a) * r));
            if (Math.abs(p.getX() - spot.getX()) < 5 && p.getZ() < spot.getZ()) continue; // deixa a frente livre para a câmera
            @SuppressWarnings("unchecked")
            var key = (net.minecraft.resources.ResourceKey<net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?, ?>>) kinds[rnd.nextInt(kinds.length)];
            features.getHolder(key).ifPresent(h -> h.value().place(level, level.getChunkSource().getGenerator(), level.random, p));
        }
        // troncos caídos e terra enraizada
        for (int i = 0; i < 6; i++) {
            BlockPos base = spot.offset(rnd.nextInt(17) - 8, 0, rnd.nextInt(17) - 8);
            if (Math.abs(base.getX() - spot.getX()) < 4 && Math.abs(base.getZ() - spot.getZ()) < 4) continue;
            boolean alongX = rnd.nextBoolean();
            for (int k = 0; k < 4; k++) {
                BlockPos q = alongX ? base.offset(k, 0, 0) : base.offset(0, 0, k);
                level.setBlock(q, Blocks.OAK_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS,
                        alongX ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z), Block.UPDATE_ALL);
            }
        }
        for (int dx = -10; dx <= 10; dx++)
            for (int dz = -10; dz <= 10; dz++) {
                if (rnd.nextFloat() < 0.15f) level.setBlock(spot.offset(dx, -1, dz), Blocks.ROOTED_DIRT.defaultBlockState(), Block.UPDATE_ALL);
                else if (rnd.nextFloat() < 0.1f) level.setBlock(spot.offset(dx, -1, dz), Blocks.MOSS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            }
    }

    /** Espalha manchas de materiais variados perto do golem. */
    private static void scatterMaterials(ServerLevel level, BlockPos spot) {
        Random rnd = new Random(42);
        BlockState[] palette = {
                Blocks.IRON_BLOCK.defaultBlockState(), Blocks.OAK_LOG.defaultBlockState(),
                Blocks.COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(),
                Blocks.STONE_BRICKS.defaultBlockState(), Blocks.MOSSY_STONE_BRICKS.defaultBlockState(),
                Blocks.STONE.defaultBlockState(), Blocks.REDSTONE_BLOCK.defaultBlockState(),
                Blocks.OXIDIZED_COPPER.defaultBlockState(), Blocks.ANDESITE.defaultBlockState()};
        int[] weight = {3, 4, 30, 28, 20, 18, 22, 2, 2, 10};
        int total = 0;
        for (int w : weight) total += w;
        for (int dx = -13; dx <= 13; dx++)
            for (int dz = -13; dz <= 13; dz++) {
                if (dx * dx + dz * dz > 169) continue;
                for (int dy = -1; dy >= -3; dy--) {
                    if (dy == -1 && rnd.nextFloat() < 0.12f) continue;
                    int r = rnd.nextInt(total), i = 0;
                    while (r >= weight[i]) r -= weight[i++];
                    level.setBlock(spot.offset(dx, dy, dz), palette[i], Block.UPDATE_ALL);
                }
            }
    }
}
