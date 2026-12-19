package dev.aetherfall.golems.dev;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.GolemConfig;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import dev.aetherfall.golems.golem.GolemBody;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Random;

/**
 * Teste das coisas novas (AG_SCENARIO=features): golem sem pernas lutando, Zoltraak, golem contra golem, monstro em
 * cima/dentro do golem e o comando Mão. AG_ONLY=LEGLESS,ZOLTRAAK,... roda só essas fases.
 */
public final class FeatureTest {
    private FeatureTest() {}

    private static final String WORLD = "golemfeatures";
    private static boolean worldCreated;
    private static ServerPlayer player;
    private static int serverTicks = -1;
    private static BlockPos spotA, spotB;
    private static GolemCoreEntity a, b;

    private static volatile String shotRequest;
    private static volatile boolean thirdPerson, quit;

    private enum Phase { SETUP, ASSEMBLE, HOLE, WATER, PUNCH, LEGLESS, ZOLTRAAK, CIRCLES, VERSUS, RIDER, INSIDE, HAND, LEVITATE, GRABGOLEM, STRIKE, CLUBGRIP, DISSOLVE, STAFFPOSE, ARCANUM, STAFFTURN, DONE }
    private static Phase phase = Phase.SETUP;
    private static int phaseStart;
    private static LivingEntity victim;
    private static String lastAction = "";
    private static int counter;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(FeatureTest::onScreen);
        NeoForge.EVENT_BUS.addListener(FeatureTest::onLogin);
        NeoForge.EVENT_BUS.addListener(FeatureTest::onServerTick);
        NeoForge.EVENT_BUS.addListener(FeatureTest::onClientTick);
        AetherGolems.LOGGER.info("[FeatureTest] ativo");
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
            if (Files.exists(dir)) try (var walk = Files.walk(dir)) { walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        } catch (Exception e) { AetherGolems.LOGGER.error("[FeatureTest] mundo antigo", e); }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.EASY, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1234L, false, false),
                ra -> {
                    // mundo plano com 40 blocos de pedra embaixo: dá para cavar buraco e lago fundos sem furar o mundo
                    var dims = ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
                    var def = net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings.getDefault(
                            ra.lookupOrThrow(Registries.BIOME), ra.lookupOrThrow(Registries.STRUCTURE_SET), ra.lookupOrThrow(Registries.PLACED_FEATURE));
                    var layers = java.util.List.of(
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(1, net.minecraft.world.level.block.Blocks.BEDROCK),
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(40, net.minecraft.world.level.block.Blocks.STONE),
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(3, net.minecraft.world.level.block.Blocks.DIRT),
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(1, net.minecraft.world.level.block.Blocks.GRASS_BLOCK));
                    var flat = def.withBiomeAndLayers(layers, java.util.Optional.empty(), def.getBiome());
                    return dims.replaceOverworldGenerator(ra, new net.minecraft.world.level.levelgen.FlatLevelSource(flat));
                },
                event.getScreen());
    }

    private static int clientTicks;
    /** Mostra a HUD (e a mão: com a HUD escondida o jogo não desenha a mão em primeira pessoa). */
    private static volatile boolean showHud;

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (clientTicks++ == 0) mc.options.renderDistance().set(8);
        mc.options.hideGui = !showHud;
        CameraType want = frontView ? CameraType.THIRD_PERSON_FRONT : thirdPerson ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON;
        if (mc.options.getCameraType() != want) mc.options.setCameraType(want);
        String s = shotRequest;
        if (s != null) {
            shotRequest = null;
            Screenshot.grab(mc.gameDirectory, s + ".png", mc.getMainRenderTarget(), msg -> AetherGolems.LOGGER.info("[FeatureTest] print {}", s));
        }
        if (quit) { AetherGolems.LOGGER.info("[FeatureTest] fim"); mc.stop(); }
    }

    // ------------------------------------------------------------------ servidor

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) { player = sp; serverTicks = 0; }
    }

    private static void shot(String name) { shotRequest = name; }

    private static void go(Phase p) {
        phase = p;
        phaseStart = serverTicks;
        lastAction = "";
        counter = 0;
        AetherGolems.LOGGER.info("[FeatureTest] ===== fase {} t={}", p, serverTicks);
    }

    private static boolean wants(Phase p) {
        String only = System.getenv("AG_ONLY");
        return only == null || only.isBlank() || java.util.Arrays.asList(only.split(",")).contains(p.name());
    }

    /** Próxima fase pedida (pula as que não estão em AG_ONLY). */
    private static void next() {
        Phase[] all = Phase.values();
        for (int i = phase.ordinal() + 1; i < all.length; i++) {
            if (all[i] == Phase.DONE || wants(all[i])) { go(all[i]); return; }
        }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (player == null || serverTicks < 0 || phase == Phase.DONE) return;
        serverTicks++;
        ServerLevel level = player.serverLevel();
        int t = serverTicks - phaseStart;
        if (a != null) logActions(a, "A");
        if (b != null && phase == Phase.VERSUS) logActions(b, "B");

        switch (phase) {
            case SETUP -> {
                if (serverTicks == 5) {
                    level.setDayTime(6000);
                    BlockPos s0 = level.getSharedSpawnPos();
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, s0.getX(), s0.getZ());
                    spotA = new BlockPos(s0.getX(), y, s0.getZ());
                    spotB = spotA.offset(34, 0, 0);
                    scatter(level, spotA, 1);
                    scatter(level, spotB, 2);
                    GolemConfig.MAX_FLYING_BLOCKS.set(64);
                    look(Vec3.atBottomCenterOf(spotA).add(0, 2, -16), Vec3.atBottomCenterOf(spotA));
                }
                if (serverTicks == 60) {
                    look(Vec3.atBottomCenterOf(spotA).add(0, 2, -14), Vec3.atBottomCenterOf(spotA));
                    player.getInventory().add(new ItemStack(Items.TOTEM_OF_UNDYING));
                    chargeSummon(level, AetherGolems.AWAKEN_GOLEM.get());
                    a = level.getEntitiesOfClass(GolemCoreEntity.class, new AABB(spotA).inflate(20)).stream().findFirst().orElse(null);
                    // o golem B é "selvagem" (sem dono): o inimigo
                    b = GolemCoreEntity.create(level, Vec3.atBottomCenterOf(spotB).add(0, 10.5, 0), 90f, 4000f, null);
                    level.addFreshEntity(b);
                    AetherGolems.LOGGER.info("[FeatureTest] golem A {} / golem B {}", a != null, b != null);
                    if (a == null) { finish(); return; }
                    a.addMana(20000); // o teste é longo
                    go(Phase.ASSEMBLE);
                }
            }
            case ASSEMBLE -> {
                look(mid().add(0, 14, -40), mid());
                if (t % 200 == 100) shot(String.format("f00-montando-%04d", t));
                boolean ready = a.getBody().state() == GolemBody.State.ACTIVE && b.getBody().state() == GolemBody.State.ACTIVE;
                if ((ready && t > 260) || t > 4000) {
                    AetherGolems.LOGGER.info("[FeatureTest] montados: A {} blocos, B {} blocos", a.getBody().blockCount(), b.getBody().blockCount());
                    shot("f01-prontos");
                    next();
                }
            }
            case HOLE -> terrain(level, t, false);
            case WATER -> terrain(level, t, true);
            case PUNCH -> punch(level, t);
            case LEGLESS -> legless(level, t);
            case ZOLTRAAK -> zoltraak(level, t);
            case CIRCLES -> circles(level, t);
            case VERSUS -> versus(level, t);
            case RIDER -> rider(level, t);
            case INSIDE -> inside(level, t);
            case HAND -> hand(level, t);
            case LEVITATE -> levitate(level, t);
            case GRABGOLEM -> grabGolem(level, t);
            case STRIKE -> strike(level, t);
            case CLUBGRIP -> clubGrip(level, t);
            case DISSOLVE -> dissolve(level, t);
            case STAFFPOSE -> staffPose(level, t);
            case ARCANUM -> arcanum(level, t);
            case STAFFTURN -> staffTurn(level, t);
            default -> {}
        }
    }

    private static void logActions(GolemCoreEntity g, String name) {
        String act = g.brain().actionName();
        String key = name + ":" + act;
        if (!lastAction.contains(key)) {
            AetherGolems.LOGGER.info("[FeatureTest] golem {} golpe {} (modo {}, de pé={}, blocos={})", name, act, g.brain().mode(),
                    g.getBody().isStanding(), g.getBody().blockCount());
            lastAction = lastAction.replaceAll(name + ":[A-Z_]+;?", "") + key + ";";
        }
    }

    /**
     * Buraco ou lago no caminho: abre uma cava funda (ou um lago fundo) na frente do A e manda ele andar por cima.
     * Ele não pode se desmontar: cai, levanta lá embaixo e sai escalando (ou anda pelo fundo do lago).
     */
    private static void terrain(ServerLevel level, int t, boolean water) {
        Vector3d r = a.getBody().root();
        double s = a.getBody().scale();
        String tag = water ? "lago" : "buraco";
        if (t == 1) {
            Vec3 c = golemLocal(a, 0, 12 * s + 4);
            net.minecraft.core.BlockPos base = net.minecraft.core.BlockPos.containing(c);
            int half = (int) Math.ceil(6 * s) + 2, depth = water ? (int) Math.round(9 * s) + 2 : (int) Math.round(7 * s) + 1;
            Vec3 f = golemDir(a);
            for (int dx = -half; dx <= half; dx++) for (int dz = -half; dz <= half; dz++) for (int dy = 0; dy < depth + 2; dy++) {
                net.minecraft.core.BlockPos p = base.offset(dx, -1 - dy, dz);
                boolean inside = dy < depth;
                level.setBlockAndUpdate(p, inside ? (water ? net.minecraft.world.level.block.Blocks.WATER.defaultBlockState()
                        : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()) : net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            }
            reforms = 0;
            a.brain().walk(new Vec3(f.x, 0, f.z));
            AetherGolems.LOGGER.info("[FeatureTest] {}: {}x{} com {} de fundo, A andando para lá (raiz y={})", tag, 2 * half + 1, 2 * half + 1, depth, String.format("%.1f", r.y));
        }
        look(golemLocal(a, -26 * s - 6, 4).add(0, 8 * s, 0), new Vec3(r.x, r.y - 4 * s, r.z));
        if (t % 20 == 0 && counter < 30) { shot(String.format("f0%d-%s-%04d", water ? 3 : 2, tag, t)); counter++; }
        if (t % 50 == 0) AetherGolems.LOGGER.info("[FeatureTest] {} t={} raiz x={} z={} y={} de pé={} blocos={} estado={} na água={}", tag, t, String.format("%.1f", r.x), String.format("%.1f", r.z), String.format("%.1f", r.y),
                a.getBody().isStanding(), a.getBody().blockCount(), a.getBody().state(), level.getFluidState(net.minecraft.core.BlockPos.containing(r.x, r.y, r.z)).isSource());
        if (t == 700) {
            a.brain().stop();
            AetherGolems.LOGGER.info("[FeatureTest] fim do {}: de pé={} blocos={}", tag, a.getBody().isStanding(), a.getBody().blockCount());
            next();
        }
    }

    private static int reforms;

    /** Soco direcionado: um ravager no chão e depois um zumbi em cima de um pilar; o golem tem que mirar a altura. */
    private static void punch(ServerLevel level, int t) {
        Vector3d r = a.getBody().root();
        double s = a.getBody().scale();
        if (t == 1) {
            victim = spawn(level, EntityType.RAVAGER, golemLocal(a, 0, 13 * s), false);
            a.brain().attack(victim);
            AetherGolems.LOGGER.info("[FeatureTest] soco: escala do A {} (altura {}), ravager a {} blocos", s, Math.round(21 * s), Math.round(13 * s));
        }
        look(golemLocal(a, -24 * s, 8 * s).add(0, 6 * s, 0), new Vec3(r.x, r.y - 4 * s, r.z).add(golemDir(a).scale(6 * s)));
        if (t == 300) {
            if (victim != null) victim.discard();
            Vec3 base = golemLocal(a, 3 * s, 12 * s);
            net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(base);
            int h = (int) Math.max(2, Math.round(8 * s));
            for (int i = 0; i < h; i++) level.setBlockAndUpdate(bp.above(i), net.minecraft.world.level.block.Blocks.DEEPSLATE_BRICKS.defaultBlockState());
            victim = spawn(level, EntityType.ZOMBIE, Vec3.atBottomCenterOf(bp.above(h)), true);
            a.brain().attack(victim);
            AetherGolems.LOGGER.info("[FeatureTest] soco: zumbi num pilar de {} blocos", h);
        }
        if (t % 12 == 0 && counter < 24 && !"NONE".equals(a.brain().actionName())) {
            shot(String.format("f05-soco-%04d-%s", t, a.brain().actionName().toLowerCase()));
            counter++;
        }
        if (t % 100 == 0) AetherGolems.LOGGER.info("[FeatureTest] soco t={} alvo {} vida={}", t, victim == null ? "-" : victim.getType().toShortString(),
                victim == null ? 0 : victim.getHealth());
        if (t == 600) {
            if (victim != null) victim.discard();
            a.brain().stop();
            next();
        }
    }

    /** Sem pernas: as pernas do A somem, ele recebe um alvo e tem que lutar deitado. */
    private static void legless(ServerLevel level, int t) {
        Vector3d r = a.getBody().root();
        if (t == 1) {
            victim = spawn(level, EntityType.RAVAGER, golemLocal(a, -3, 9), false);
            int n = a.getBody().debugBreakLegs(level);
            AetherGolems.LOGGER.info("[FeatureTest] pernas do A arrancadas: {} blocos", n);
        }
        look(golemLocal(a, -22, 6).add(0, -2, 0), new Vec3(r.x, r.y - 6, r.z).add(golemDir(a).scale(4)));
        if (t == 40) {
            a.brain().attack(victim);
            AetherGolems.LOGGER.info("[FeatureTest] A mandado atacar sem pernas: modo={} de pé={}", a.brain().mode(), a.getBody().isStanding());
        }
        if (t > 40 && t % 15 == 0 && counter < 18 && !"NONE".equals(a.brain().actionName())) {
            shot(String.format("f10-sem-pernas-%04d-%s", t, a.brain().actionName().toLowerCase()));
            counter++;
        }
        if (t % 100 == 0) AetherGolems.LOGGER.info("[FeatureTest] sem pernas t={} ravager vida={} pernas={} blocos={}",
                t, victim.getHealth(), a.getBody().legsHolding(), a.getBody().blockCount());
        if (t == 700) {
            victim.discard();
            a.brain().stop();
            AetherGolems.LOGGER.info("[FeatureTest] fim sem pernas: pernas de pé {} blocos {}", a.getBody().legsHolding(), a.getBody().blockCount());
        }
        if (t > 700 && (a.getBody().isStanding() || t > 2200)) {
            AetherGolems.LOGGER.info("[FeatureTest] pernas cresceram de volta? {} (t={})", a.getBody().isStanding(), t);
            shot("f11-pernas-de-volta");
            next();
        }
    }

    private static int bBefore;

    private static final String[] SCHOOLS = {"evocation", "fire", "ice", "lightning", "holy", "ender", "blood", "nature", "eldritch"};

    /**
     * Círculos mágicos: o jogador segura um cajado do Iron's, com a câmera atrás dele; pisca o círculo de cada escola
     * (um por vez, com print) e depois conjura o Zoltraak de verdade (pelo caminho do Iron's) para ver o círculo
     * crescer na ponta do cajado e a pose de apontar.
     */
    private static void circles(ServerLevel level, int t) {
        Vector3d c = b.getBody().coreWorld(level);
        Vec3 core = new Vec3(c.x, c.y, c.z);
        Vec3 eye = core.add(3, 2, -16);
        if (t == 1) {
            net.minecraft.world.item.Item staff = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                    .filter(i -> i instanceof io.redspace.ironsspellbooks.item.weapons.StaffItem).findFirst().orElse(null);
            if (staff != null) player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(staff));
            AetherGolems.LOGGER.info("[FeatureTest] círculos: cajado {}", staff);
            thirdPerson = true;
        }
        look(eye, core);
        int k = (t - 10) / 30;
        if (t >= 10 && (t - 10) % 30 == 0 && k < SCHOOLS.length) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                    new dev.aetherfall.golems.net.MagicCircles.Flash(player.getId(), SCHOOLS[k], "teste:" + SCHOOLS[k]));
        }
        if (t >= 10 && (t - 10) % 30 == 6 && k < SCHOOLS.length) shot(String.format("f40-circulo-%s", SCHOOLS[k]));
        int z0 = 10 + SCHOOLS.length * 30 + 10;
        if (t == z0) {
            MagicData md = MagicData.getPlayerMagicData(player);
            boolean ok = AetherGolems.ZOLTRAAK.get().attemptInitiateCast(player.getMainHandItem(), 3, level, player, CastSource.COMMAND, false, "mainhand");
            AetherGolems.LOGGER.info("[FeatureTest] zoltraak de verdade: começou={} conjurando={}", ok, md.isCasting());
        }
        if (t == z0 + 8) shot("f41-zoltraak-carregando");
        if (t == z0 + 40) shot("f42-zoltraak-carga-alta");
        if (t == z0 + 61) shot("f43-zoltraak-disparo");
        if (t == z0 + 63) shot("f44-zoltraak-disparo-b");
        if (t > z0 + 100) { thirdPerson = false; next(); }
    }

    /** Zoltraak no golem B: blocos apagados, regeneração travada e comparação da velocidade de regeneração. */
    private static void zoltraak(ServerLevel level, int t) {
        Vector3d c = b.getBody().coreWorld(level);
        Vec3 core = new Vec3(c.x, c.y, c.z);
        Vec3 eye = core.add(-2, 1, -20);
        if (t == 1) bBefore = b.getBody().blockCount();
        if (t == 10 || t == 40 || t == 70) {
            // #1 toque rápido no peito; #2 carga cheia no ombro (decepa o braço); #3 carga cheia no quadril (a perna)
            Vec3 aim = core;
            if (t != 10) {
                var want = t == 40 ? dev.aetherfall.golems.golem.GolemBlueprint.Part.UPPER_ARM_LEFT : dev.aetherfall.golems.golem.GolemBlueprint.Part.THIGH_RIGHT;
                for (GolemBody.Joint j : b.getBody().joints(level)) if (j.part() == want) aim = new Vec3(j.at().x, j.at().y, j.at().z);
                eye = aim.add(-2, 1, -20);
            }
            look(eye, aim);
            chargeCast(level, AetherGolems.ZOLTRAAK.get(), t == 10 ? 1 : 6);
            AetherGolems.LOGGER.info("[FeatureTest] zoltraak #{}: B {} blocos, regeneração travada {} ticks, núcleo vida {}",
                    t / 30 + 1, b.getBody().blockCount(), b.getBody().suppressTicks(), b.getHealth());
            thirdPerson = false;
        }
        if (t == 11 || t == 41 || t == 71) shot(String.format("f20-zoltraak-%03d", t));
        if (t > 80) look(eye.add(-6, 2, -4), core);
        if (t == 90) { shot("f21-furos"); bBefore = b.getBody().blockCount(); }
        if (t == 290) {
            int now = b.getBody().blockCount();
            AetherGolems.LOGGER.info("[FeatureTest] regeneração com zoltraak em 10 s: {} -> {} (+{}) travada={}", bBefore, now, now - bBefore, b.getBody().regenSuppressed());
            shot("f22-dez-segundos-depois");
        }
        if (t > 290 && !b.getBody().regenSuppressed() && bBefore >= 0) {
            bBefore = -b.getBody().blockCount() - 1;
            counter = t;
        }
        if (bBefore < 0 && t == counter + 200) {
            int start = -bBefore - 1, now = b.getBody().blockCount();
            AetherGolems.LOGGER.info("[FeatureTest] regeneração SEM zoltraak em 10 s: {} -> {} (+{})", start, now, now - start);
            next();
        }
        if (t > 3000) next();
    }

    private static int bStart;

    /** A ataca B apontando a magia de ataque para o corpo do B. */
    private static void versus(ServerLevel level, int t) {
        if (t == 1) {
            bStart = b.getBody().blockCount();
            Vector3d c = b.getBody().coreWorld(level);
            Vec3 eye = Vec3.atBottomCenterOf(spotA).add(10, 4, -14);
            look(eye, new Vec3(c.x, c.y, c.z));
            cast(level, AetherGolems.COMMAND_ATTACK.get(), 1);
            AetherGolems.LOGGER.info("[FeatureTest] magia de ataque apontada para o B: modo do A={} alvo é o B={}", a.brain().mode(),
                    b.getUUID().equals(a.brain().targetId()));
        }
        Vector3d ra = a.getBody().root(), rb = b.getBody().root();
        Vec3 m = new Vec3((ra.x + rb.x) / 2, ra.y - 4, (ra.z + rb.z) / 2);
        look(m.add(0, 10, -34), m);
        if (t % 25 == 0 && counter < 30) { shot(String.format("f30-golem-vs-golem-%04d-%s", t, a.brain().actionName().toLowerCase())); counter++; }
        if (t % 100 == 0) AetherGolems.LOGGER.info("[FeatureTest] luta t={} dist={} B blocos={} (perdeu {}) B núcleo vida={} B de pé={}",
                t, String.format("%.1f", Math.hypot(ra.x - rb.x, ra.z - rb.z)), b.getBody().blockCount(), bStart - b.getBody().blockCount(),
                b.getHealth(), b.getBody().isStanding());
        if (t >= 1400 || !b.isAlive()) {
            AetherGolems.LOGGER.info("[FeatureTest] fim da luta: B perdeu {} blocos, B vivo={}", bStart - b.getBody().blockCount(), b.isAlive());
            a.brain().stop();
            next();
        }
    }

    /** Um zumbi em cima do ombro do A: ele tem que se sacudir e tirar. */
    private static void rider(ServerLevel level, int t) {
        Vector3d r = a.getBody().root();
        if (t == 20) {
            Vec3 sh = golemLocal(a, 6, 0).add(0, 8.2, 0);
            victim = spawn(level, EntityType.ZOMBIE, sh, true);
            victim.moveTo(sh.x, sh.y, sh.z);
            AetherGolems.LOGGER.info("[FeatureTest] zumbi no ombro em y={} (raiz y={})", String.format("%.1f", sh.y), String.format("%.1f", r.y));
        }
        look(golemLocal(a, -14, 14).add(0, 2, 0), new Vec3(r.x, r.y + 2, r.z));
        if (t > 20 && t % 8 == 0 && counter < 16 && t < 200) { shot(String.format("f40-montado-%03d-%s", t, a.brain().actionName().toLowerCase())); counter++; }
        if (t > 20 && t % 20 == 0 && victim != null)
            AetherGolems.LOGGER.info("[FeatureTest] zumbi t={} y={} contato={} dist do centro={}", t, String.format("%.1f", victim.getY()),
                    a.getBody().contactOf(level, victim), String.format("%.1f", Math.hypot(victim.getX() - r.x, victim.getZ() - r.z)));
        if (t == 260) { victim.discard(); next(); }
    }

    /** Um zumbi dentro de um buraco no peito do A: ele tem que explodir e se remontar. */
    private static void inside(ServerLevel level, int t) {
        if (t == 20) {
            Vector3d c = a.getBody().coreWorld(level);
            Vec3 hole = new Vec3(c.x, c.y + 1, c.z).add(golemDir(a).scale(1.5));
            int n = a.getBody().damageAt(level, hole, 1.9, 40, true, null);
            victim = spawn(level, EntityType.ZOMBIE, hole.add(0, -0.9, 0), true);
            victim.moveTo(hole.x, hole.y - 0.9, hole.z);
            AetherGolems.LOGGER.info("[FeatureTest] buraco no peito ({} blocos) e zumbi lá dentro: contato={}", n, a.getBody().contactOf(level, victim));
        }
        Vector3d r = a.getBody().root();
        look(golemLocal(a, -12, 16).add(0, 1, 0), new Vec3(r.x, r.y, r.z));
        if (t > 20 && t % 8 == 0 && counter < 14 && t < 220) { shot(String.format("f50-dentro-%03d-%s", t, a.brain().actionName().toLowerCase())); counter++; }
        if (t > 20 && t % 20 == 0 && victim != null)
            AetherGolems.LOGGER.info("[FeatureTest] zumbi (dentro) t={} dist do centro={} vida={} contato={} estado A={}", t,
                    String.format("%.1f", Math.hypot(victim.getX() - r.x, victim.getZ() - r.z)), victim.getHealth(),
                    a.getBody().contactOf(level, victim), a.getBody().state());
        if (t >= 300 && a.getBody().state() == GolemBody.State.ACTIVE) { victim.discard(); next(); }
        if (t > 2000) next();
    }

    /** Comando Mão: o jogador no chão pede a mão, sobe nela e é levantado até o ombro. */
    private static void hand(ServerLevel level, int t) {
        if (t == 1) {
            Vec3 at = golemLocal(a, 0, 15);
            int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(at.x), (int) Math.floor(at.z));
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
            Vector3d r = a.getBody().root();
            Vec3 d = new Vec3(r.x - at.x, 0, r.z - at.z);
            float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
            player.connection.teleport(at.x, gy, at.z, yaw, 0);
            thirdPerson = true;
        }
        if (t == 20) {
            cast(level, AetherGolems.COMMAND_HAND.get(), 1);
            AetherGolems.LOGGER.info("[FeatureTest] Mão: modo={}", a.brain().mode());
        }
        if (t > 20 && t % 10 == 0 && counter < 40) { shot(String.format("f60-mao-%04d-%s", t, a.brain().actionName().toLowerCase())); counter++; }
        // quando a mão está no chão, o jogador sobe nela
        if (t > 80 && climbed < 0 && "OFFER_HAND".equals(a.brain().actionName())) {
            boolean left = true;
            Vector3d f = a.getBody().fistWorld(level, true), g = a.getBody().fistWorld(level, false);
            Vector3d fist = f == null ? g : g == null ? f : (f.distanceSquared(player.getX(), player.getY(), player.getZ()) < g.distanceSquared(player.getX(), player.getY(), player.getZ()) ? f : g);
            if (fist != null && t > 110) {
                player.connection.teleport(fist.x, fist.y + 1.6, fist.z, player.getYRot(), 20);
                climbed = t;
                AetherGolems.LOGGER.info("[FeatureTest] jogador subiu na mão em y={}", String.format("%.1f", fist.y + 1.6));
            }
        }
        if (climbed > 0 && t % 10 == 0)
            AetherGolems.LOGGER.info("[FeatureTest] na mão t={} jogador y={} no chão={} golpe={}", t, String.format("%.1f", player.getY()),
                    player.onGround(), a.brain().actionName());
        if ((climbed > 0 && t > climbed + 320) || t > 1500) {
            AetherGolems.LOGGER.info("[FeatureTest] fim da Mão: jogador y={} (chão {})", String.format("%.1f", player.getY()), spotA.getY());
            go(Phase.DONE);
            finishLater = 40;
        }
    }

    private static int climbed = -1;
    private static int finishLater = -1;

    static {
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> { if (finishLater > 0 && --finishLater == 0) finish(); });
    }

    // ------------------------------------------------------------------ levitação

    private static java.util.UUID levBody;
    private static net.minecraft.world.entity.Entity levCow;
    private static Vec3 levSite;

    private static Vec3 levBodyPos(ServerLevel level) {
        var sub = dev.aetherfall.golems.physics.SablePhysics.get(level, levBody);
        if (sub == null) return null;
        var p = sub.logicalPose().position();
        return new Vec3(p.x(), p.y(), p.z());
    }

    /**
     * Levitação: um bloco de pedra 3x2x2 (corpo do Sable) longe dos golens. O jogador pega, leva a mira para cima e para
     * o lado (o bloco segue), segura Shift e gira, dá um tranco e solta (arremesso). Depois ergue uma vaca.
     */
    private static void levitate(ServerLevel level, int t) {
        if (t == 1) {
            BlockPos s0 = spotA.offset(-40, 0, -20);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, s0.getX(), s0.getZ());
            BlockPos base = new BlockPos(s0.getX(), y, s0.getZ());
            levSite = Vec3.atBottomCenterOf(base);
            levBody = dev.aetherfall.golems.physics.SablePhysics.spawnBlockBody(level, base, net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState());
            var sub = dev.aetherfall.golems.physics.SablePhysics.get(level, levBody);
            java.util.Set<Long> chunks = new java.util.HashSet<>();
            for (int x = 0; x < 3; x++) for (int yy = 0; yy < 2; yy++) for (int z = 0; z < 2; z++) {
                if (x == 0 && yy == 0 && z == 0) continue;
                var st = (x + yy + z) % 3 == 0 ? net.minecraft.world.level.block.Blocks.MOSSY_STONE_BRICKS : net.minecraft.world.level.block.Blocks.STONE_BRICKS;
                dev.aetherfall.golems.physics.SablePhysics.setBlock(sub, new BlockPos(x, yy, z), st.defaultBlockState(), chunks);
            }
            levCow = EntityType.COW.create(level);
            levCow.moveTo(levSite.x + 6, levSite.y, levSite.z + 2, 0, 0);
            ((net.minecraft.world.entity.Mob) levCow).setNoAi(true); // senão ela sai andando e a mira erra
            level.addFreshEntity(levCow);
            net.minecraft.world.item.Item staff = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                    .filter(i -> i instanceof io.redspace.ironsspellbooks.item.weapons.StaffItem).findFirst().orElse(null);
            if (staff != null) player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(staff));
            thirdPerson = true;
            AetherGolems.LOGGER.info("[FeatureTest] levitação: corpo {} em {}", levBody, levSite);
        }
        Vec3 eye = levSite.add(1.5, 2.2, -8);
        Vec3 aim = levSite.add(1.5, 1.0, 1.0);
        if (t < 10) look(eye, aim);
        if (t == 10) {
            boolean ok = AetherGolems.LEVITATE.get().attemptInitiateCast(player.getMainHandItem(), 3, level, player, CastSource.COMMAND, false, "mainhand");
            AetherGolems.LOGGER.info("[FeatureTest] levitação começou={}", ok);
        }
        if (t > 10 && t <= 40) { // a mira sobe e vai para a direita: o bloco tem que ir junto
            double k = (t - 10) / 30.0;
            look(eye, aim.add(-3 * k, 3.5 * k, 0));
        }
        if (t == 38) shot("f50-levitar-3p");
        if (t == 42) { thirdPerson = false; showHud = true; } // com a HUD escondida o jogo não desenha a mão
        if (t == 50) shot("f51-levitar-1p");
        if (t == 54) { thirdPerson = true; showHud = false; }
        if (t == 60) player.setShiftKeyDown(true);
        if (t > 60 && t <= 90) { // Shift: o bloco fica parado e a mira gira ele
            double k = (t - 60) / 30.0;
            look(eye, aim.add(-3 + 2 * k, 3.5 - 4 * k, 0));
        }
        if (t == 88) shot("f52-girando");
        if (t == 92) player.setShiftKeyDown(false);
        if (t > 95 && t <= 104) { // volta a mira e dá o tranco para a esquerda
            double k = (t - 95) / 9.0;
            look(eye, aim.add(-3 + 10 * k * k, 3.0, 0));
        }
        if (t == 104) {
            io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player);
            AetherGolems.LOGGER.info("[FeatureTest] levitação: soltou (arremesso)");
        }
        if (t == 108) shot("f53-arremesso");
        if (t >= 10 && t <= 140 && t % 6 == 0) {
            Vec3 p = levBodyPos(level);
            AetherGolems.LOGGER.info("[FeatureTest] levitação t={} bloco em {} (chão y={}) conjurando={}", t,
                    p == null ? "sumiu" : String.format("%.1f %.1f %.1f", p.x, p.y, p.z), levSite.y,
                    MagicData.getPlayerMagicData(player).isCasting());
        }
        // a vaca
        if (t >= 140 && t < 150) look(eye, levCow.position().add(0, 0.7, 0));
        if (t == 150) {
            boolean ok = AetherGolems.LEVITATE.get().attemptInitiateCast(player.getMainHandItem(), 3, level, player, CastSource.COMMAND, false, "mainhand");
            AetherGolems.LOGGER.info("[FeatureTest] levitação da vaca começou={}", ok);
        }
        if (t > 150 && t <= 175) look(eye, levSite.add(6, 1.5 + (t - 150) * 0.12, 2));
        if (t == 174) shot("f54-vaca");
        if (t % 5 == 0 && t >= 150 && t <= 200) AetherGolems.LOGGER.info("[FeatureTest] vaca t={} y={} (chão {})", t, String.format("%.2f", levCow.getY()), levSite.y);
        if (t == 180) io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player);
        if (t > 210) { thirdPerson = false; next(); }
    }

    /** Levitação na mão do golem: a mão fica presa, ele para e se sacode, e uma hora se solta. */
    private static void grabGolem(ServerLevel level, int t) {
        if (t == 1) {
            a.brain().stop();
            net.minecraft.world.item.Item staff = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                    .filter(i -> i instanceof io.redspace.ironsspellbooks.item.weapons.StaffItem).findFirst().orElse(null);
            if (staff != null) player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(staff));
            thirdPerson = true;
        }
        Vector3d f = a.getBody().fistWorld(level, true);
        if (f == null) { AetherGolems.LOGGER.info("[FeatureTest] pegar golem: sem mão"); next(); return; }
        if (grabEye == null) grabEye = golemLocal(a, 10, 14).add(0, 6, 0);
        if (t < 12) look(grabEye, new Vec3(f.x, f.y, f.z));
        if (t == 12) {
            boolean ok = AetherGolems.LEVITATE.get().attemptInitiateCast(player.getMainHandItem(), 3, level, player, CastSource.COMMAND, false, "mainhand");
            grabFist = new Vec3(f.x, f.y, f.z);
            AetherGolems.LOGGER.info("[FeatureTest] pegar golem: começou={} mão em {}", ok, grabFist);
        }
        if (t > 12 && t <= 60) look(grabEye, grabFist.add(0, (t - 12) * 0.03, 0)); // puxa um pouco para cima
        if (t > 12 && t % 10 == 0) {
            AetherGolems.LOGGER.info("[FeatureTest] pegar golem t={} preso={} parte={} mão {} (andou {}) golpe={} conjurando={}", t,
                    a.getBody().isHeld(), a.getBody().heldPart(), String.format("%.1f %.1f %.1f", f.x, f.y, f.z),
                    String.format("%.1f", new Vec3(f.x, f.y, f.z).distanceTo(grabFist)), a.brain().actionName(),
                    MagicData.getPlayerMagicData(player).isCasting());
        }
        if (t == 40 || t == 100 || t == 170) shot(String.format("f70-pegar-golem-%04d", t));
        if (t == 260) { io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player); }
        if (t > 300) { thirdPerson = false; next(); }
    }

    private static Vec3 grabEye, grabFist;
    private static BlockPos pillarTop;

    /** Ordem de atacar o topo de um pilar: ele tem que socar aquele bloco, não bater no chão. */
    private static void strike(ServerLevel level, int t) {
        if (t == 1) {
            Vec3 c = golemLocal(a, 0, 13);
            BlockPos base = BlockPos.containing(c.x, c.y, c.z);
            for (int y = 0; y < 7; y++) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++)
                level.setBlock(base.offset(dx, y, dz), Blocks.DIRT.defaultBlockState(), 3);
            pillarTop = base.above(6);
            a.brain().strikeAt(Vec3.atCenterOf(pillarTop).add(0, 0.2, 0));
            thirdPerson = false;
            AetherGolems.LOGGER.info("[FeatureTest] soco no pilar: topo {}", pillarTop);
        }
        look(golemLocal(a, -16, 8).add(0, 8, 0), Vec3.atCenterOf(pillarTop));
        if (t % 20 == 0) {
            int left = 0;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!level.getBlockState(pillarTop.offset(dx, 0, dz)).isAir()) left++;
            AetherGolems.LOGGER.info("[FeatureTest] soco t={} golpe={} modo={} topo do pilar {} de 9 blocos", t, a.brain().actionName(), a.brain().mode(), left);
        }
        if (t % 15 == 0 && counter < 14) { shot(String.format("f71-soco-%04d-%s", t, a.brain().actionName().toLowerCase())); counter++; }
        if (t > 320) { thirdPerson = false; next(); }
    }

    private static LivingEntity clubVictim;

    /** Força pegar arma e bater: como ele segura e onde o golpe cai. */
    private static void clubGrip(ServerLevel level, int t) {
        if (t == 1) {
            clubVictim = spawn(level, EntityType.ZOMBIE, golemLocal(a, 0, 16), false);
            a.brain().attack(clubVictim);
            a.brain().debugForce("GRAB_CLUB");
            thirdPerson = true;
        }
        if (a.brain().holdingClub()) a.brain().debugForce("CLUB");
        look(golemLocal(a, -18, 6).add(0, 7, 0), golemLocal(a, 0, 6).add(0, 6, 0));
        if (t % 10 == 0 && counter < 30) { shot(String.format("f72-arma-%04d-%s", t, a.brain().actionName().toLowerCase())); counter++; }
        if (t > 420) { a.brain().debugForce(null); a.brain().stop(); clubVictim.discard(); thirdPerson = false; next(); }
    }

    /** O golem morre: o chão tem que ficar arrumado (buracos tapados, nada flutuando). */
    private static void dissolve(ServerLevel level, int t) {
        Vector3d r = a.getBody().root();
        Vec3 c = new Vec3(r.x, r.y + a.getBody().shape().feetY(), r.z);
        if (t == 1) {
            AetherGolems.LOGGER.info("[FeatureTest] desmonte: antes {}", groundReport(level, BlockPos.containing(c)));
            look(c.add(0, 22, -26), c);
            shot("f80-antes-de-morrer");
            dissolveAt = BlockPos.containing(c);
            a.getBody().collapse();
        }
        look(Vec3.atCenterOf(dissolveAt).add(0, 22, -26), Vec3.atCenterOf(dissolveAt));
        if (t == 60) shot("f81-caindo");
        if (t > 40 && (a.isRemoved() || a.getBody().isDissolved()) && dissolvedAt < 0) dissolvedAt = t;
        if (dissolvedAt > 0 && t == dissolvedAt + 20) {
            AetherGolems.LOGGER.info("[FeatureTest] desmonte: depois {}", groundReport(level, dissolveAt));
            shot("f82-depois");
        }
        if ((dissolvedAt > 0 && t > dissolvedAt + 40) || t > 1600) next();
    }

    private static BlockPos dissolveAt;
    private static int dissolvedAt = -1;

    /** Quantos blocos soltos no ar e quantos buracos abertos há em volta. */
    private static String groundReport(ServerLevel level, BlockPos c) {
        int floating = 0, holes = 0, mound = 0;
        for (int dx = -16; dx <= 16; dx++) for (int dz = -16; dz <= 16; dz++) {
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX() + dx, c.getZ() + dz);
            if (top < spotA.getY()) holes += spotA.getY() - top;
            if (top > spotA.getY()) mound += top - spotA.getY();
            for (int y = spotA.getY() + 1; y < top; y++) {
                BlockPos p = new BlockPos(c.getX() + dx, y, c.getZ() + dz);
                if (!level.getBlockState(p).isAir() && level.getBlockState(p.below()).isAir()) floating++;
            }
        }
        return "flutuando=" + floating + " buracos=" + holes + " monte=" + mound;
    }

    private static volatile boolean frontView;

    /** Conjurando com o cajado em terceira pessoa: o cajado aponta para a frente e o círculo nasce na ponta. */
    private static void staffPose(ServerLevel level, int t) {
        Vec3 site = Vec3.atBottomCenterOf(spotA).add(-30, 0, -30);
        Vec3 eye = site.add(0, 1.62, 0);
        if (t == 1) {
            net.minecraft.world.item.Item staff = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                    .filter(i -> i instanceof io.redspace.ironsspellbooks.item.weapons.StaffItem).findFirst().orElse(null);
            if (staff != null) player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(staff));
            thirdPerson = true;
        }
        if (t < 200) look(eye, eye.add(0, -0.15, 10));
        if (t == 10) {
            boolean ok = AetherGolems.ZOLTRAAK.get().attemptInitiateCast(player.getMainHandItem(), 3, level, player, CastSource.COMMAND, false, "mainhand");
            AetherGolems.LOGGER.info("[FeatureTest] pose do cajado: conjurando={}", ok);
        }
        if (t == 30) shot("f90-cajado-costas");
        if (t == 34) frontView = true;
        if (t == 44) shot("f91-cajado-frente");
        if (t == 50) { frontView = false; thirdPerson = false; showHud = true; }
        if (t == 60) shot("f92-cajado-1p");
        if (t == 66) { showHud = false; io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player); }
        if (t > 90) next();
    }

    private static java.util.List<net.minecraft.world.item.Item> arcStaffs;

    /** Os cajados do arcanum: parado (cristal girando devagar), lançando magia (brilho), depois (apagou), no chão e na barra. */
    private static void arcanum(ServerLevel level, int t) {
        if (arcStaffs == null) {
            arcStaffs = net.minecraft.core.registries.BuiltInRegistries.ITEM.entrySet().stream()
                    .filter(e -> e.getKey().location().getNamespace().equals("arcanum") && e.getKey().location().getPath().endsWith("_staff"))
                    .map(java.util.Map.Entry::getValue).sorted(java.util.Comparator.comparing(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getPath()))
                    .toList();
            AetherGolems.LOGGER.info("[FeatureTest] cajados do arcanum: {}", arcStaffs.stream().map(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).getPath()).toList());
            if (arcStaffs.isEmpty()) { next(); return; }
        }
        Vec3 site = Vec3.atBottomCenterOf(spotA).add(-30, 0, -40);
        Vec3 eye = site.add(0, 1.62, 0);
        int per = 60, n = arcStaffs.size();
        if (t < n * per) {
            int i = t / per, k = t % per;
            String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(arcStaffs.get(i)).getPath();
            look(eye, eye.add(0, -0.1, 10));
            if (k == 1) {
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(arcStaffs.get(i)));
                thirdPerson = true; frontView = true; showHud = false;
            }
            if (k == 14) shot("a" + (i < 10 ? "0" : "") + i + "-" + id + "-1parado");
            if (k == 16) {
                io.redspace.ironsspellbooks.api.spells.AbstractSpell sp = io.redspace.ironsspellbooks.api.registry.SpellRegistry.getSpell("irons_spellbooks:firebolt");
                boolean ok = sp.attemptInitiateCast(player.getMainHandItem(), 1, level, player, CastSource.COMMAND, false, "mainhand");
                AetherGolems.LOGGER.info("[FeatureTest] {}: magia lançada={} brilho={}", id, ok, player.getMainHandItem().getComponentsPatch());
            }
            if (k == 20) shot("a" + (i < 10 ? "0" : "") + i + "-" + id + "-2magia");
            if (k == 52) shot("a" + (i < 10 ? "0" : "") + i + "-" + id + "-3depois");
            return;
        }
        int u = t - n * per;
        if (u == 1) {
            frontView = false; thirdPerson = false;
            // no chão: os 15 em fila na frente do jogador
            for (int i = 0; i < n; i++) {
                net.minecraft.world.entity.item.ItemEntity ie = new net.minecraft.world.entity.item.ItemEntity(level,
                        site.x - 3.5 + (i % 8), site.y + 0.2, site.z + 3 + (i / 8) * 1.2, new ItemStack(arcStaffs.get(i)));
                ie.setNoPickUpDelay(); ie.setPickUpDelay(32767); ie.setDeltaMovement(Vec3.ZERO);
                level.addFreshEntity(ie);
            }
            for (int i = 0; i < 9 && i < n; i++) player.getInventory().setItem(i, new ItemStack(arcStaffs.get(i)));
            player.getInventory().selected = 4;
        }
        if (u < 120) look(eye, site.add(0, 0, 4));
        if (u == 40) { showHud = true; }
        if (u == 50) shot("a90-chao-e-barra");
        // primeira pessoa conjurando com um cajado de cristal girando
        if (u == 60) { showHud = false; player.getInventory().selected = 0;
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(arcStaffs.stream().filter(it -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it).getPath().equals("golden_sun_staff")).findFirst().orElse(arcStaffs.get(0)))); }
        if (u >= 60 && u < 120) look(eye, eye.add(0, -0.1, 10));
        if (u == 66) {
            io.redspace.ironsspellbooks.api.magic.MagicData md = io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player);
            md.getPlayerCooldowns().clearCooldowns();
            md.setMana(1000);
            boolean ok = io.redspace.ironsspellbooks.api.registry.SpellRegistry.getSpell("irons_spellbooks:ray_of_frost")
                    .attemptInitiateCast(player.getMainHandItem(), 1, level, player, CastSource.COMMAND, false, "mainhand");
            AetherGolems.LOGGER.info("[FeatureTest] 1ª pessoa com cajado novo: conjurando={}", ok);
        }
        if (u == 80) shot("a91-1p-golden-sun");
        if (u == 84) thirdPerson = true;
        if (u == 96) shot("a92-3p-costas-golden-sun");
        if (u == 100) { io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player); thirdPerson = false; }
        if (u > 120) next();
    }

    /** Primeira pessoa conjurando e virando a câmera de um lado para o outro: a mão não pode sair do cajado. */
    private static void staffTurn(ServerLevel level, int t) {
        String[] ids = {"arcanum:amethyst_knot_staff", "irons_spellbooks:graybeard_staff"};
        int per = 130, i = t / per, k = t % per;
        if (i >= ids.length) { showHud = false; next(); return; }
        Vec3 eye = Vec3.atBottomCenterOf(spotA).add(-30, 1.62, -40);
        if (k == 1) {
            net.minecraft.world.item.Item it = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(ids[i]));
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(it));
            thirdPerson = false; frontView = false; showHud = true;
        }
        if (k == 10) {
            io.redspace.ironsspellbooks.api.magic.MagicData md = io.redspace.ironsspellbooks.api.magic.MagicData.getPlayerMagicData(player);
            md.getPlayerCooldowns().clearCooldowns();
            md.setMana(1000);
            boolean ok = io.redspace.ironsspellbooks.api.registry.SpellRegistry.getSpell("irons_spellbooks:ray_of_frost")
                    .attemptInitiateCast(player.getMainHandItem(), 1, level, player, CastSource.COMMAND, false, "mainhand");
            AetherGolems.LOGGER.info("[FeatureTest] virando com {}: conjurando={}", ids[i], ok);
        }
        // vira de um lado para o outro (rápido), olhando um pouco para baixo
        double yaw = k < 20 ? 0 : Math.sin((k - 20) * 0.16) * 70;
        double rad = Math.toRadians(yaw);
        look(eye, eye.add(Math.sin(rad) * 10, -1.2, Math.cos(rad) * 10));
        String n = ids[i].substring(ids[i].indexOf(':') + 1);
        for (int sk : new int[]{30, 42, 54, 66, 78, 90}) if (k == sk) shot("v" + i + "-" + n + "-" + sk);
        if (k == 110) io.redspace.ironsspellbooks.api.util.Utils.serverSideCancelCast(player);
    }

    private static void finish() { phase = Phase.DONE; quit = true; exitWatchdog(); }

    /** Às vezes o jogo trava ao salvar os corpos do Sable na saída: depois de 60 s, fecha à força (só no teste). */
    static void exitWatchdog() {
        Thread th = new Thread(() -> {
            try { Thread.sleep(60_000); } catch (InterruptedException ignored) {}
            AetherGolems.LOGGER.warn("[teste] o jogo não fechou sozinho: fechando à força");
            Runtime.getRuntime().halt(0);
        }, "golem-test-exit");
        th.setDaemon(true);
        th.start();
    }

    // ------------------------------------------------------------------ ajudas

    private static LivingEntity spawn(ServerLevel level, EntityType<? extends Mob> type, Vec3 at, boolean ai) {
        Mob m = type.create(level);
        m.moveTo(at.x, ai ? at.y : level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(at.x), (int) Math.floor(at.z)), at.z, 0, 0);
        m.setNoAi(!ai);
        m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
        m.setHealth(400);
        if (ai) m.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        m.setPersistenceRequired();
        level.addFreshEntity(m);
        return m;
    }

    private static void cast(ServerLevel level, AbstractSpell spell, int lvl) {
        MagicData md = MagicData.getPlayerMagicData(player);
        boolean ok = spell.checkPreCastConditions(level, lvl, player, md);
        AetherGolems.LOGGER.info("[FeatureTest] conjurando {}: pré-condições {}", spell.getSpellId(), ok);
        if (ok) spell.onCast(level, lvl, player, CastSource.SPELLBOOK, md);
        md.resetAdditionalCastData();
    }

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

    /** Magia de segurar (Zoltraak): {@code pulses} meios-segundos carregando no nível 3, e solta. */
    private static void chargeCast(ServerLevel level, AbstractSpell spell, int pulses) {
        MagicData md = MagicData.getPlayerMagicData(player);
        for (int i = 0; i < pulses; i++) spell.onCast(level, 3, player, CastSource.SPELLBOOK, md);
        spell.onServerCastComplete(level, 3, player, md, true);
        AetherGolems.LOGGER.info("[FeatureTest] {} carregado {} pulso(s)", spell.getSpellId(), pulses);
    }

    private static void look(Vec3 eye, Vec3 target) {
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        Vec3 d = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
        player.connection.teleport(eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.setYHeadRot(yaw);
        player.setDeltaMovement(Vec3.ZERO);
    }

    private static Vec3 mid() {
        return new Vec3((spotA.getX() + spotB.getX()) / 2.0, spotA.getY(), (spotA.getZ() + spotB.getZ()) / 2.0);
    }

    private static Vec3 golemDir(GolemCoreEntity g) {
        Vector3d f = dev.aetherfall.golems.physics.GolemMath.yaw(g.getBody().yaw()).transform(new Vector3d(0, 0, 1));
        return new Vec3(f.x, 0, f.z);
    }

    /** Ponto no chão no espaço do golem (x esquerda, z frente). */
    private static Vec3 golemLocal(GolemCoreEntity g, double x, double z) {
        Vector3d r = g.getBody().root();
        Vector3d p = dev.aetherfall.golems.physics.GolemMath.yaw(g.getBody().yaw()).transform(new Vector3d(x, 0, z));
        return new Vec3(r.x + p.x, r.y + g.getBody().shape().feetY(), r.z + p.z);
    }

    private static void scatter(ServerLevel level, BlockPos spot, int seed) {
        Random rnd = new Random(seed);
        BlockState[] palette = {Blocks.COBBLESTONE.defaultBlockState(), Blocks.MOSSY_COBBLESTONE.defaultBlockState(),
                Blocks.STONE.defaultBlockState(), Blocks.STONE_BRICKS.defaultBlockState(), Blocks.ANDESITE.defaultBlockState(),
                seed == 2 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.MOSSY_STONE_BRICKS.defaultBlockState()};
        for (int dx = -14; dx <= 14; dx++)
            for (int dz = -14; dz <= 14; dz++) {
                if (dx * dx + dz * dz > 196) continue;
                for (int dy = -1; dy >= -4; dy--) {
                    if (dy == -1 && rnd.nextFloat() < 0.12f) continue;
                    level.setBlock(spot.offset(dx, dy, dz), palette[rnd.nextInt(palette.length)], 3);
                }
            }
    }
}
