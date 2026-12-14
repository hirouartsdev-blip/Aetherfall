package dev.aetherfall.golems.dev;

import dev.aetherfall.golems.AetherGolems;
import dev.aetherfall.golems.entity.GolemCoreEntity;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.ISpellContainerMutable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Random;

/**
 * Cena para o usuário jogar (AG_SCENARIO=arena): mundo plano, um monte de obsidiana de onde nasce um golem selvagem
 * de obsidiana, umas manchas de obsidiana no chão (não o chão todo) e um cajado com as magias do mod. Não mexe na
 * HUD nem na câmera (F1 e F5 ficam com o jogador) e não fecha o jogo sozinha.
 */
public final class ArenaTest {
    private ArenaTest() {}

    private static final String WORLD = "golemarena";
    private static boolean worldCreated;
    private static ServerPlayer player;
    private static int ticks = -1;
    private static BlockPos mound;

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ArenaTest::onScreen);
        NeoForge.EVENT_BUS.addListener(ArenaTest::onLogin);
        NeoForge.EVENT_BUS.addListener(ArenaTest::onServerTick);
        AetherGolems.LOGGER.info("[Arena] ativo");
    }

    private static void onScreen(ScreenEvent.Init.Post event) {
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
        } catch (Exception e) { AetherGolems.LOGGER.error("[Arena] mundo antigo", e); }
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(4321L, false, false),
                ra -> {
                    var dims = ra.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
                    var def = net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings.getDefault(
                            ra.lookupOrThrow(Registries.BIOME), ra.lookupOrThrow(Registries.STRUCTURE_SET), ra.lookupOrThrow(Registries.PLACED_FEATURE));
                    var layers = java.util.List.of(
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(1, Blocks.BEDROCK),
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(30, Blocks.STONE),
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(3, Blocks.DIRT),
                            new net.minecraft.world.level.levelgen.flat.FlatLayerInfo(1, Blocks.GRASS_BLOCK));
                    var flat = def.withBiomeAndLayers(layers, java.util.Optional.empty(), def.getBiome());
                    return dims.replaceOverworldGenerator(ra, new net.minecraft.world.level.levelgen.FlatLevelSource(flat));
                },
                event.getScreen());
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && player == null) { player = sp; ticks = 0; }
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (player == null || ticks < 0 || ticks > 100) return;
        ticks++;
        ServerLevel level = player.serverLevel();
        if (ticks == 5) {
            level.setDayTime(6000);
            BlockPos s0 = level.getSharedSpawnPos();
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, s0.getX(), s0.getZ());
            BlockPos spawn = new BlockPos(s0.getX(), y, s0.getZ());
            mound = spawn.offset(0, 0, 18);
            buildMound(level, mound);
            floorPatches(level, mound);
            player.teleportTo(level, spawn.getX() + 0.5, y, spawn.getZ() + 0.5, 0f, 10f); // olhando para o monte (+Z)
            player.getInventory().clearContent();
            player.getInventory().add(staff());
            player.getInventory().add(new ItemStack(Items.TOTEM_OF_UNDYING));
            // os cajados novos do arcanum (se estiver instalado), já com as magias, na mochila
            BuiltInRegistries.ITEM.entrySet().stream()
                    .filter(en -> en.getKey().location().getNamespace().equals("arcanum") && en.getKey().location().getPath().endsWith("_staff"))
                    .sorted(java.util.Map.Entry.comparingByKey())
                    .forEach(en -> player.getInventory().add(withSpells(new ItemStack(en.getValue()))));
        }
        if (ticks == 40) {
            // golem selvagem (sem dono): nasce em cima do monte e se monta com a obsidiana
            GolemCoreEntity g = GolemCoreEntity.create(level, Vec3.atBottomCenterOf(mound).add(0, 10.5, 0), 180f, 4000f, null);
            level.addFreshEntity(g);
            player.sendSystemMessage(Component.literal("§5[Arena]§r golem de obsidiana se montando no monte à frente. "
                    + "No criativo ele não te ataca: use §e/gamemode survival§r para lutar. O cajado tem as magias do mod."));
            AetherGolems.LOGGER.info("[Arena] golem de obsidiana criado em {}", mound);
        }
    }

    /** Monte de obsidiana (meio elipsoide, raio 8, altura 5) em cima da grama: dá ~670 blocos para o golem. */
    private static void buildMound(ServerLevel level, BlockPos c) {
        Random rnd = new Random(7);
        for (int dx = -8; dx <= 8; dx++) for (int dz = -8; dz <= 8; dz++) for (int dy = 0; dy < 5; dy++) {
            double e = (dx * dx + dz * dz) / 64.0 + (dy * dy) / 25.0;
            if (e > 1.0 + rnd.nextDouble() * 0.15) continue;
            level.setBlock(c.offset(dx, dy, dz), (rnd.nextFloat() < 0.1f ? Blocks.CRYING_OBSIDIAN : Blocks.OBSIDIAN).defaultBlockState(), 3);
        }
    }

    /** Manchas de obsidiana no chão em volta (umas poucas, irregulares), não o chão todo. */
    private static void floorPatches(ServerLevel level, BlockPos c) {
        Random rnd = new Random(11);
        for (int k = 0; k < 9; k++) {
            double a = rnd.nextDouble() * Math.PI * 2, r = 12 + rnd.nextDouble() * 10;
            BlockPos p = c.offset((int) (Math.cos(a) * r), -1, (int) (Math.sin(a) * r));
            int size = 2 + rnd.nextInt(3);
            for (int dx = -size; dx <= size; dx++) for (int dz = -size; dz <= size; dz++) {
                if (dx * dx + dz * dz > size * size + rnd.nextInt(3)) continue;
                level.setBlock(p.offset(dx, 0, dz), Blocks.OBSIDIAN.defaultBlockState(), 3);
            }
        }
    }

    /** Cajado do Iron's com as magias do mod (os comandos aparecem sozinhos na roda). */
    private static ItemStack staff() {
        Item item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "graybeard_staff")).orElse(Items.STICK);
        return withSpells(new ItemStack(item));
    }

    private static ItemStack withSpells(ItemStack stack) {
        ISpellContainerMutable c = ISpellContainer.create(6, true, false).mutableCopy();
        c.addSpell(AetherGolems.AWAKEN_GOLEM.get(), 3, true);
        c.addSpell(AetherGolems.AWAKEN_NATURE_GOLEM.get(), 3, true);
        c.addSpell(AetherGolems.ZOLTRAAK.get(), 5, true);
        c.addSpell(AetherGolems.LEVITATE.get(), 3, true);
        ISpellContainer.set(stack, c.toImmutable());
        return stack;
    }
}
