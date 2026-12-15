package dev.aetherfall.expeditions.client;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.aetherfall.expeditions.PortalEntity;
import io.redspace.ironsspellbooks.entity.spells.portal.PortalRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
public final class ExpeditionPortalRenderer extends EntityRenderer<PortalEntity> {
    public ExpeditionPortalRenderer(EntityRendererProvider.Context c){super(c);}
    @Override public void render(PortalEntity e,float yaw,float partial,PoseStack pose,MultiBufferSource buffer,int light){
        int color=switch(e.difficulty()){case 1->0xff52df91;case 2->0xff51bbff;case 3->0xffba70ff;default->0xffff5555;};
        // BeaconRenderer adds its own half-block offset. Keep the column centered above
        // this entity, beginning at the top of the gateway rather than inside the player.
        pose.pushPose();pose.translate(-.5,e.beamOffsetY(),-.5);
        // Same radii as the vanilla beacon: retain a readable core at a distance.
        BeaconRenderer.renderBeaconBeam(pose,buffer,BeaconRenderer.BEAM_LOCATION,partial,1.0f,e.level().getGameTime(),0,e.beamHeight(),color,.2f,.25f);
        pose.popPose();
        float scale=e.role()==0?1.6f:1.3f;pose.pushPose();pose.mulPose(Axis.YP.rotationDegrees(-e.getYRot()));pose.scale(scale,scale,scale);
        // This Iron's release ships the grayscale animated square portal only.
        // Requesting a tinted round variant resolves a texture that is absent from its JAR.
        PortalRenderer.renderPortal(PortalRenderer.NORMAL,pose,buffer,e.tickCount,partial,false,color);pose.popPose();
        if(entityRenderDispatcher.distanceToSqr(e)<1600){
            pose.pushPose();pose.translate(0,3.6,0);pose.mulPose(entityRenderDispatcher.cameraOrientation());pose.scale(-.022f,-.022f,.022f);
            String title=e.role()==0?dev.aetherfall.expeditions.NativeAdapter.displayName(e.title()):e.role()==1?"Retorno — entrada":"Retorno — área final";
            String[] lines=e.ready()
                ?new String[]{title,"Dificuldade "+e.difficulty()+"  ·  "+(e.remaining()/60)+":"+String.format("%02d",e.remaining()%60),"Risco de morte no vazio"}
                :new String[]{title,"Preparando dungeon",e.preparation().isBlank()?"Aguarde a preparação":e.preparation()};
            for(int n=0;n<lines.length;n++)getFont().drawInBatch(Component.literal(lines[n]),-getFont().width(lines[n])/2f,n*11,color,false,pose.last().pose(),buffer,Font.DisplayMode.NORMAL,0x60000000,LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        super.render(e,yaw,partial,pose,buffer,light);
    }
    @Override public ResourceLocation getTextureLocation(PortalEntity e){return PortalRenderer.NORMAL.getTextureLocation(true,0xff51bbff);}
}
