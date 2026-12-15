package dev.aetherfall.expeditions.visual;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import dev.aetherfall.expeditions.ExpeditionConfig;
import dev.aetherfall.expeditions.ExpeditionData;
import dev.aetherfall.expeditions.ExpeditionService;
import dev.aetherfall.expeditions.PortalEntity;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Test-only, isolated beacon scene. This source set is never included in the release JAR. */
@Mod(value="aetherfall_expeditions_visual",dist=Dist.CLIENT)
public final class VisualCheck {
    private static final int BASE_Y=80;
    private static final BlockPos REFERENCE_BEACON=new BlockPos(35,BASE_Y,0);
    private static final String[] SHOTS={"beacon-portais-perto-42.png","beacon-portais-96-blocos.png","beacon-portais-192-blocos.png","beacon-portais-acima-da-base-310.png"};
    private static final double[][] CAMERAS={{6.5,BASE_Y+4,42.5,-10},{6.5,BASE_Y+4,96.5,-8},{6.5,BASE_Y+4,192.5,-6},{6.5,BASE_Y+310,56.5,0}};
    private final JsonObject manifest=new JsonObject();
    private final JsonArray shots=new JsonArray();
    private final long began=System.nanoTime();
    private int ticks,phase,shot;
    private boolean hidden;
    private volatile boolean ready;
    private volatile Throwable error;

    public VisualCheck(){
        manifest.addProperty("purpose","Isolated portal beacon rendering; no dungeon, copied player world, shaders or full pack.");
        manifest.addProperty("base_y",BASE_Y);
        manifest.addProperty("native_reference","Minecraft orange-stained-glass beacon with active iron base");
        manifest.add("screenshots",shots);
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event){
        Minecraft mc=Minecraft.getInstance();
        if(!hidden){GLFW.glfwHideWindow(mc.getWindow().getWindow());mc.options.pauseOnLostFocus=false;hidden=true;}
        try{
            if(error!=null)throw new RuntimeException(error);
            if(System.nanoTime()-began>480_000_000_000L)throw new AssertionError("Isolated beacon visual timeout");
            if(mc.screen instanceof BackupConfirmScreen screen){
                var field=BackupConfirmScreen.class.getDeclaredField("onProceed");field.setAccessible(true);
                ((BackupConfirmScreen.Listener)field.get(screen)).proceed(true,false);return;
            }
            if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return;
            ticks++;
            if(phase==0&&ticks>=60){
                phase=1;ticks=0;
                mc.options.hideGui=true;mc.options.renderDistance().set(14);mc.options.simulationDistance().set(5);
                mc.options.fov().set(75);mc.options.setCameraType(CameraType.FIRST_PERSON);mc.options.bobView().set(false);mc.setScreen(null);
                UUID id=mc.player.getUUID();var server=mc.getSingleplayerServer();
                if(server==null)throw new AssertionError("Visual scene requires its own integrated server");
                server.execute(()->{
                    try{
                        ExpeditionConfig.AUTOMATIC.set(false);
                        var data=ExpeditionData.get(server);
                        if(!data.assignments.isEmpty()||!data.instances.isEmpty())throw new AssertionError("Visual world must be freshly created, with no previous expeditions");
                        data.nextSpawn=System.currentTimeMillis()+7*3_600_000L;
                        var level=server.overworld();
                        level.setDayTime(18000);level.setWeatherParameters(1_000_000,0,false,false);
                        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,server);
                        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false,server);
                        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,server);
                        server.getPlayerList().setViewDistance(14);
                        for(int x=-32;x<=40;x++)for(int z=-8;z<=16;z++)level.setBlock(new BlockPos(x,BASE_Y-1,z),Blocks.POLISHED_DEEPSLATE.defaultBlockState(),3);
                        long now=System.currentTimeMillis();
                        for(int n=0;n<4;n++){
                            var instance=new ExpeditionData.Instance();
                            instance.id=UUID.nameUUIDFromBytes(("isolated-beacon-scene/"+n).getBytes(StandardCharsets.UTF_8));
                            instance.index=n;instance.structure="dungeons_arise:bandit_towers";instance.difficulty=n+1;
                            instance.state=ExpeditionData.State.OPEN;instance.opened=now;instance.expires=now+7*3_600_000L;
                            instance.origin=new BlockPos(-18+n*12,BASE_Y,0);
                            int cell=(n+1)*4096;
                            instance.entry=new BlockPos(cell,BASE_Y,0);instance.end=new BlockPos(cell+8,BASE_Y,0);
                            instance.bounds=new BoundingBox(cell-12,BASE_Y-1,-12,cell+20,BASE_Y+20,12);
                            data.instances.put(instance.id,instance);
                            var portal=new PortalEntity(PortalEntity.TYPE.get(),level);
                            portal.setUUID(UUID.nameUUIDFromBytes((instance.id+"/portal/0").getBytes(StandardCharsets.UTF_8)));
                            portal.setup(instance,0);portal.setPos(instance.origin.getX()+.5,BASE_Y,.5);
                            instance.portals.add(portal.getUUID());level.addFreshEntity(portal);
                        }
                        for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++)level.setBlock(REFERENCE_BEACON.offset(dx,-1,dz),Blocks.IRON_BLOCK.defaultBlockState(),3);
                        level.setBlock(REFERENCE_BEACON,Blocks.BEACON.defaultBlockState(),3);
                        level.setBlock(REFERENCE_BEACON.above(),Blocks.ORANGE_STAINED_GLASS.defaultBlockState(),3);
                        data.setDirty();
                        var player=server.getPlayerList().getPlayer(id);
                        if(player==null)throw new AssertionError("Visual player missing");
                        player.setGameMode(GameType.CREATIVE);player.getAbilities().flying=true;player.onUpdateAbilities();
                        positionServerCamera(mc,id,0);ready=true;
                    }catch(Throwable failure){error=failure;}
                });
            }else if(phase==1&&ready&&ticks>=200){
                // Wait for network entity/chunk data, native beacon scanning and native beacon block-entity rendering.
                if(!mc.getResourceManager().getResource(net.minecraft.client.renderer.blockentity.BeaconRenderer.BEAM_LOCATION).isPresent())throw new AssertionError("Vanilla beacon texture missing");
                if(!(mc.level.getBlockEntity(REFERENCE_BEACON) instanceof BeaconBlockEntity beacon)||beacon.getBeamSections().isEmpty())throw new AssertionError("Native orange reference beacon is not active in the client");
                capture(mc,shot);
                if(++shot==SHOTS.length){
                    manifest.addProperty("status","PASS");manifest.addProperty("elapsed_seconds",(System.nanoTime()-began)/1_000_000_000.0);
                    writeManifest(mc);
                    Files.writeString(mc.gameDirectory.toPath().resolve("VISUAL-PASS.txt"),"PASS: four synchronized difficulty beacons, native orange reference, 42/96/192-block screenshots and camera 310 blocks above the portal base; horizontal range and frustum/culling bounds verified. No shader or full-pack certification.\n");
                    LogUtils.getLogger().info("[EXPEDITION_VISUAL] BEACON PASS: {} captures; horizontal, elevated and culling checks passed",shot);
                    phase=3;mc.stop();
                }else{
                    ticks=0;ready=false;UUID id=mc.player.getUUID();var server=mc.getSingleplayerServer();int next=shot;
                    server.execute(()->{try{positionServerCamera(mc,id,next);ready=true;}catch(Throwable failure){error=failure;}});
                }
            }
        }catch(Throwable failure){
            LogUtils.getLogger().error("[EXPEDITION_VISUAL] BEACON FAIL",failure);
            manifest.addProperty("status","FAIL");manifest.addProperty("error",failure.toString());
            try{writeManifest(mc);Files.writeString(mc.gameDirectory.toPath().resolve("VISUAL-FAIL.txt"),failure.toString()+"\n");}catch(Exception ignored){}
            phase=3;mc.stop();
        }
    }

    private void positionServerCamera(Minecraft mc,UUID playerId,int index){
        var server=mc.getSingleplayerServer();var player=server.getPlayerList().getPlayer(playerId);double[] camera=CAMERAS[index];
        player.setYRot(180);player.setXRot((float)camera[3]);
        if(!ExpeditionService.get(server).move(player,server.overworld(),BlockPos.containing(camera[0],camera[1],camera[2])))throw new AssertionError("Visual camera move failed");
        player.getAbilities().flying=true;player.onUpdateAbilities();
    }

    private void capture(Minecraft mc,int index)throws Exception{
        var camera=mc.gameRenderer.getMainCamera();Vec3 position=camera.getPosition();
        if(position.distanceTo(new Vec3(CAMERAS[index][0],CAMERAS[index][1]+mc.player.getEyeHeight(),CAMERAS[index][2]))>4)throw new AssertionError("Client camera did not synchronize: "+position);
        var frustum=mc.levelRenderer.getFrustum();if(frustum==null)throw new AssertionError("Render frustum unavailable");
        List<PortalEntity> portals=new ArrayList<>();for(var entity:mc.level.entitiesForRendering())if(entity instanceof PortalEntity portal&&portal.role()==0)portals.add(portal);
        if(portals.size()!=4)throw new AssertionError("Expected four synchronized exterior portals at shot "+index+", got "+portals.size());
        portals.sort(java.util.Comparator.comparingInt(PortalEntity::difficulty));
        JsonObject measurement=new JsonObject();measurement.addProperty("file",SHOTS[index]);measurement.addProperty("camera_x",position.x);measurement.addProperty("camera_y",position.y);measurement.addProperty("camera_z",position.z);
        measurement.addProperty("camera_yaw",camera.getYRot());measurement.addProperty("camera_pitch",camera.getXRot());measurement.addProperty("render_distance_chunks",mc.options.renderDistance().get());
        JsonArray entities=new JsonArray();int baseOutsideFrustum=0;
        for(PortalEntity portal:portals){
            if(!portal.ready())throw new AssertionError("Visual portal was not synchronized OPEN");
            if(portal.beamHeight()!=1024)throw new AssertionError("Exterior beam is not vanilla-length 1024");
            AABB bounds=portal.getBoundingBoxForCulling();double exactTop=Math.max(portal.getBoundingBox().maxY,portal.getY()+portal.beamOffsetY()+portal.beamHeight());
            if(Math.abs(bounds.maxY-exactTop)>.0001)throw new AssertionError("Beam culling top differs from actual rendered top: "+bounds.maxY+" / "+exactTop);
            if(!portal.shouldRender(position.x,position.y,position.z))throw new AssertionError("Portal culled by distance at shot "+index+" difficulty "+portal.difficulty());
            if(!frustum.isVisible(bounds))throw new AssertionError("Beam bounding box culled by frustum at shot "+index+" difficulty "+portal.difficulty());
            boolean rendererVisible=mc.getEntityRenderDispatcher().shouldRender(portal,frustum,position.x,position.y,position.z);
            if(!rendererVisible)throw new AssertionError("Entity renderer unexpectedly culled portal beam");
            if(!frustum.isVisible(portal.getBoundingBox()))baseOutsideFrustum++;
            JsonObject entity=new JsonObject();entity.addProperty("difficulty",portal.difficulty());entity.addProperty("x",portal.getX());entity.addProperty("y",portal.getY());entity.addProperty("z",portal.getZ());
            entity.addProperty("beam_height",portal.beamHeight());entity.addProperty("beam_offset_y",portal.beamOffsetY());entity.addProperty("culling_top_y",bounds.maxY);entity.addProperty("distance_squared_3d",portal.distanceToSqr(position));
            entity.addProperty("horizontal_distance",Math.hypot(portal.getX()-position.x,portal.getZ()-position.z));entity.addProperty("base_in_frustum",frustum.isVisible(portal.getBoundingBox()));
            entity.addProperty("beam_in_frustum",true);entity.addProperty("renderer_visible",rendererVisible);entities.add(entity);
        }
        if(index==3){
            if(position.y-BASE_Y<=256)throw new AssertionError("Elevated test camera must be more than 256 blocks above the base");
            if(baseOutsideFrustum<4)throw new AssertionError("Elevated scene must prove every portal base is outside the frustum");
        }
        measurement.add("portals",entities);shots.add(measurement);
        var output=mc.gameDirectory.toPath().resolve("screenshots").resolve(SHOTS[index]);Files.createDirectories(output.getParent());
        try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(output);}
        writeManifest(mc);
        LogUtils.getLogger().info("[EXPEDITION_VISUAL] BEACON shot {} camera={} portals={} basesOutsideFrustum={}",SHOTS[index],position,portals.size(),baseOutsideFrustum);
    }

    private void writeManifest(Minecraft mc)throws Exception{
        Files.writeString(mc.gameDirectory.toPath().resolve("BEACON-VISUAL-MANIFEST.json"),new GsonBuilder().setPrettyPrinting().create().toJson(manifest)+"\n");
    }
}
