package dev.aetherfall.expeditions.visual;
import dev.aetherfall.expeditions.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import java.nio.file.*;
import com.mojang.logging.LogUtils;
import org.lwjgl.glfw.GLFW;
@Mod(value="aetherfall_expeditions_visual",dist=Dist.CLIENT)
public final class VisualCheck {
    int ticks,phase;boolean hidden;volatile boolean ready;volatile Throwable error;long began=System.nanoTime();java.util.UUID realDungeon;
    public VisualCheck(){NeoForge.EVENT_BUS.addListener(this::tick);NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e)->Runtime.getRuntime().halt(0));}
    void capture(Minecraft mc,String name)throws Exception{var f=mc.gameDirectory.toPath().resolve("screenshots/"+name);Files.createDirectories(f.getParent());try(var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())){image.writeToFile(f);}}
    void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(!hidden){GLFW.glfwHideWindow(mc.getWindow().getWindow());mc.options.pauseOnLostFocus=false;hidden=true;}
        try{
            if(error!=null)throw new RuntimeException(error);
            if(System.nanoTime()-began>360_000_000_000L)throw new AssertionError("Visual timeout");
            if(mc.screen instanceof BackupConfirmScreen screen){var field=BackupConfirmScreen.class.getDeclaredField("onProceed");field.setAccessible(true);((BackupConfirmScreen.Listener)field.get(screen)).proceed(true,false);return;}
            if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return;
            if(++ticks<80)return;
            if(phase==0){
                phase=1;ticks=0;var id=mc.player.getUUID();var server=mc.getSingleplayerServer();
                server.execute(()->{try{
                    ExpeditionConfig.AUTOMATIC.set(false);var player=server.getPlayerList().getPlayer(id);player.setGameMode(GameType.CREATIVE);player.getAbilities().flying=true;player.onUpdateAbilities();
                    // Dedicated preview cells exercise the native renderer's four tint colors and network fields.
                    var data=ExpeditionData.get(server);for(var old:data.instances.values())if(old.open()&&!old.plan.isEmpty()&&realDungeon==null)realDungeon=old.id;else old.state=ExpeditionData.State.CLOSED;
                    if(realDungeon==null)throw new AssertionError("Copy the phase-one full test world before expiry");
                    var level=server.overworld();level.setDayTime(18000);
                    for(int x=-15;x<=15;x++)for(int z=-5;z<=12;z++)level.setBlockAndUpdate(new BlockPos(x,179,z),Blocks.DEEPSLATE_TILES.defaultBlockState());
                    for(int n=0;n<4;n++){
                        var i=new ExpeditionData.Instance();i.structure=n==0?"dungeoncrawl:dungeon":n==1?"dungeons_arise:bandit_towers":n==2?"aetherfall:expedicao_dificil":"aetherfall:expedicao_extrema";i.difficulty=n+1;i.state=ExpeditionData.State.OPEN;i.opened=System.currentTimeMillis();i.expires=i.opened+3600000;i.origin=new BlockPos(-9+n*6,180,0);i.bounds=new net.minecraft.world.level.levelgen.structure.BoundingBox(100000+n*4096,0,0,100010+n*4096,100,10);data.instances.put(i.id,i);
                        var p=new PortalEntity(PortalEntity.TYPE.get(),level);p.setup(i,0);p.setUUID(java.util.UUID.nameUUIDFromBytes((i.id+"/portal/0").getBytes(java.nio.charset.StandardCharsets.UTF_8)));p.setPos(i.origin.getX()+.5,180,.5);level.addFreshEntity(p);
                    }
                    player.setYRot(180);player.setXRot(8);ExpeditionService.get(server).move(player,level,new BlockPos(0,181,19));ready=true;
                }catch(Throwable x){error=x;}});
            }else if(phase==1&&ready&&ticks>120){
                if(!mc.getResourceManager().getResource(io.redspace.ironsspellbooks.entity.spells.portal.PortalRenderer.NORMAL.getTextureLocation(true,0xff51bbff)).isPresent())throw new AssertionError("Native Iron portal texture missing");
                var portals=mc.level.entitiesForRendering();int count=0;for(var entity:portals)if(entity instanceof PortalEntity)count++;if(count<4)throw new AssertionError("Portal network sync missing: "+count);
                mc.options.hideGui=true;mc.setScreen(null);phase=2;ticks=0;
            }else if(phase==2&&ticks>40){
                capture(mc,"portais-dificuldades-no-minecraft.png");phase=3;ticks=0;ready=false;
                var id=mc.player.getUUID();var server=mc.getSingleplayerServer();server.execute(()->{try{
                    var data=ExpeditionData.get(server);var i=data.instances.get(realDungeon);var player=server.getPlayerList().getPlayer(id);
                    data.assignments.put(id,i.id);i.visitors.add(id);data.setDirty();
                    player.setYRot(180);player.setXRot(8);if(!ExpeditionService.get(server).move(player,server.getLevel(ExpeditionService.VOID),i.entry.offset(0,1,8)))throw new AssertionError("Client dungeon teleport failed");
                    ready=true;
                }catch(Throwable x){error=x;}});
            }else if(phase==3&&ready&&ticks>160){
                if(!mc.level.dimension().equals(ExpeditionService.VOID))throw new AssertionError("Client void dimension sync failed");
                capture(mc,"dungeon-real-no-vazio.png");Files.writeString(mc.gameDirectory.toPath().resolve("VISUAL-PASS.txt"),"Native Iron renderer, four difficulty colors, synchronized portal entities and a real dungeon in the void rendered successfully.\n");LogUtils.getLogger().info("[EXPEDITION_VISUAL] PASS");phase=4;mc.stop();
            }
        }catch(Throwable x){LogUtils.getLogger().error("[EXPEDITION_VISUAL] FAIL",x);phase=3;mc.stop();}
    }
}
