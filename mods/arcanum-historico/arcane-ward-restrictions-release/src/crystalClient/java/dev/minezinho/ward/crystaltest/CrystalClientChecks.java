package dev.minezinho.ward.crystaltest;

import com.mojang.logging.LogUtils;
import dev.minezinho.ward.crystal.ArcaneCrystalClusterBlock;
import dev.minezinho.ward.crystal.ClusterShapeData;
import dev.minezinho.ward.crystal.WardCrystals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Files;
import java.util.List;

@Mod(value="arcane_ward_crystal_client", dist=Dist.CLIENT)
public final class CrystalClientChecks {
    private int ticks, frames, assertions;
    private boolean hidden, validated;
    private volatile boolean sceneReady;
    private boolean sceneStarted;
    private final long start = System.nanoTime();
    public CrystalClientChecks() { NeoForge.EVENT_BUS.addListener(this::tick); }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!hidden) {
            mc.options.pauseOnLostFocus = false;
            GLFW.glfwHideWindow(mc.getWindow().getWindow()); hidden = true;
        }
        try {
            if (System.nanoTime() - start > 180_000_000_000L) throw new AssertionError("client loading timeout");
            if (mc.screen instanceof BackupConfirmScreen backup) {
                var listener = BackupConfirmScreen.class.getDeclaredField("onProceed");
                listener.setAccessible(true);
                ((BackupConfirmScreen.Listener) listener.get(backup)).proceed(true, false);
                return;
            }
            if (!validated) {
                if (mc.level == null || mc.player == null || mc.getOverlay() != null || ++ticks < 40) return;
                validate(mc);
                validated = true;
                mc.options.fov().set(80);
                mc.setScreen(new Preview());
            } else if (!sceneStarted && ++frames == 40) {
                capture(mc, "cristais-no-minecraft.png");
                sceneStarted = true;
                frames = 0;
                mc.setScreen(null);
                mc.options.hideGui = true;
                createLightScene(mc);
            } else if (sceneStarted && sceneReady && ++frames >= 100) {
                capture(mc, "cristais-iluminando-o-ambiente.png");
                for (int i = 0; i < 3; i++) {
                    BlockPos source = new BlockPos(-8 + i * 8, 180, 0);
                    int expected = 6 + i * 3;
                    check(mc.level.getBrightness(LightLayer.BLOCK, source) == expected,
                            "real block light at crystal " + i + ": expected=" + expected + " actual=" + mc.level.getBrightness(LightLayer.BLOCK, source));
                    BlockPos neighbor=source.north(3);
                    int propagated=0;
                    for(int size=0;size<3;size++) for(int part=0;part<27;part++) if(ClusterShapeData.used(size,Direction.NORTH,part)) {
                        BlockPos emitter=new BlockPos(-8+size*8,180,0).offset(ClusterShapeData.offset(part));
                        propagated=Math.max(propagated,6+size*3-emitter.distManhattan(neighbor));
                    }
                    check(mc.level.getBrightness(LightLayer.BLOCK, neighbor) == propagated,
                            "crystal light propagates into surrounding air " + i);
                    check(mc.level.getBrightness(LightLayer.SKY, source.above()) == 0, "sealed scene has no skylight " + i);
                }
                LogUtils.getLogger().info("[CRYSTAL_CLIENT] PASS {} assertions; models and native world lighting", assertions);
                mc.stop();
            }
        } catch (Throwable error) {
            LogUtils.getLogger().error("[CRYSTAL_CLIENT] FAIL after {} assertions", assertions, error);
            mc.stop();
        }
    }

    private void capture(Minecraft mc, String name) throws java.io.IOException {
        var file = mc.gameDirectory.toPath().resolve("screenshots/" + name);
        Files.createDirectories(file.getParent());
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(file); }
    }

    private void createLightScene(Minecraft mc) {
        var playerId = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            var level = server.overworld();
            server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.setDayTime(18000);
            for (int x = -15; x <= 15; x++) for (int z = -6; z <= 15; z++) for (int y = 179; y <= 186; y++) {
                boolean shell = y == 179 || y == 186 || x == -15 || x == 15 || z == -6 || z == 15;
                level.setBlock(new BlockPos(x,y,z), shell ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
            }
            var blocks = List.of(WardCrystals.SMALL_CLUSTER.get(), WardCrystals.MEDIUM_CLUSTER.get(), WardCrystals.LARGE_CLUSTER.get());
            for (int i = 0; i < 3; i++) blocks.get(i).placeFormation(level,new BlockPos(-8+i*8,180,0),blocks.get(i).defaultBlockState());
            var player = server.getPlayerList().getPlayer(playerId);
            player.setGameMode(GameType.CREATIVE);
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, .5, 181, 12.5, 180, 12);
            sceneReady = true;
        });
    }

    private void validate(Minecraft mc) {
        for (var block : List.of(WardCrystals.SMALL_CLUSTER.get(), WardCrystals.MEDIUM_CLUSTER.get(), WardCrystals.LARGE_CLUSTER.get())) {
            for (var facing : Direction.Plane.HORIZONTAL) {
                int total=0;
                boolean bright = false, dim = false;
                for(int part=0;part<27;part++) {
                if(!ClusterShapeData.used(block.size(),facing,part)) continue;
                var state = block.defaultBlockState().setValue(ArcaneCrystalClusterBlock.FACING, facing);
                state=state.setValue(ArcaneCrystalClusterBlock.PART,part);
                var model = mc.getBlockRenderer().getBlockModel(state);
                check(model != mc.getModelManager().getMissingModel(), "block model resolved for " + block + facing);
                var quads = model.getQuads(state, null, RandomSource.create(44), ModelData.EMPTY, RenderType.cutout());
                check(!quads.isEmpty(), "visible formation piece bakes its clipped mesh");
                total+=quads.size();
                for (var quad : quads) {
                    check(!quad.getSprite().contents().name().getPath().contains("missingno"), "facet texture resolved");
                    var vertices = quad.getVertices();
                    for (int v = 0; v < 4; v++) {
                        int offset = v * 8;
                        for (int k = 0; k < 3; k++) {
                            float coordinate = Float.intBitsToFloat(vertices[offset+k]);
                            check(Float.isFinite(coordinate) && coordinate >= -.001f && coordinate <= 1.001f,
                                    "mesh remains within the placement/selection cell");
                        }
                        bright |= vertices[offset+6] == 0x00F000F0;
                        dim |= vertices[offset+6] != 0x00F000F0;
                    }
                }
                }
                check(total>=75 && bright && dim, "complete formation retains facets, emissive crown and shaded body");
            }
            var item = mc.getItemRenderer().getModel(new ItemStack(block.asItem()), null, null, 0);
            check(item != mc.getModelManager().getMissingModel(), "inventory item shares the native 3D mesh");
            check(!new ItemStack(block.asItem()).getHoverName().getString().contains("block.arcane_ward"), "Portuguese item name resolved");
        }
    }

    private void check(boolean value, String message) { if (!value) throw new AssertionError(message); assertions++; }

    private static final class Preview extends Screen {
        private final List<ItemStack> items = List.of(WardCrystals.SMALL_CLUSTER_ITEM.toStack(),
                WardCrystals.MEDIUM_CLUSTER_ITEM.toStack(), WardCrystals.LARGE_CLUSTER_ITEM.toStack());
        Preview() { super(Component.literal("Cristais Arcanos")); }
        @Override public void render(GuiGraphics graphics, int x, int y, float partial) {
            graphics.fill(0, 0, width, height, 0xff0b1721);
            com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
            graphics.drawCenteredString(font, "CRISTAIS ARCANOS · ARCANE WARD 0.4.0", width/2, 30, 0xd9f9ff);
            graphics.drawCenteredString(font, "Modelos 3D carregados pelo Minecraft / NeoForge", width/2, 50, 0x86afbf);
            String[] names = {"PEQUENO", "MÉDIO", "GRANDE"};
            String[] drops = {"1–2 fragmentos", "3–5 fragmentos", "6–9 fragmentos / 25%: cristal inteiro"};
            for (int i = 0; i < 3; i++) {
                int center = width * (i*2+1) / 6;
                float scale = Math.min(width / 3f / 19, (height - 160) / 17f);
                graphics.pose().pushPose();
                graphics.pose().translate(center - 8*scale, height/2f - 8*scale, 0);
                graphics.pose().scale(scale, scale, scale);
                graphics.renderItem(items.get(i), 0, 0);
                graphics.pose().popPose();
                graphics.drawCenteredString(font, names[i], center, height-85, 0xcbf6ff);
                graphics.drawCenteredString(font, drops[i], center, height-65, 0x86afbf);
            }
            graphics.drawCenteredString(font, "Pontas emissivas · faíscas no mundo · som ao minerar e quebrar", width/2, height-25, 0x6f9aa8);
        }
        @Override public boolean isPauseScreen() { return false; }
    }
}
