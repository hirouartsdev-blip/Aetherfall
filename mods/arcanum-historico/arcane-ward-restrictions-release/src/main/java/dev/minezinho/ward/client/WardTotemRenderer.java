package dev.minezinho.ward.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.minezinho.ward.WardMod;
import dev.minezinho.ward.WardTotemBlockEntity;
import dev.minezinho.ward.WardTotemBlock;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;

/** Two-block shrine, drawn as a bounded mesh with a compact open crystal chamber. */
public final class WardTotemRenderer implements BlockEntityRenderer<WardTotemBlockEntity> {
    // The installed Waystones texture is referenced at runtime; its artwork is not bundled in this mod.
    private static final ResourceLocation STONE=ModList.get().isLoaded("waystones")?
        ResourceLocation.fromNamespaceAndPath("waystones","textures/block/andesite_waystone.png"):
        ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID,"textures/misc/stone_atlas.png");
    private static final ResourceLocation WHITE=ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID,"textures/misc/white.png");
    private static final ResourceLocation RUNES=ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID,"textures/misc/runes.png");
    private static final ResourceLocation FACETS=ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID,"textures/misc/crystal_facets.png");
    private final WardTotemGeometry.Model model;
    public WardTotemRenderer(BlockEntityRendererProvider.Context context){model=WardTotemGeometry.load();}
    @Override public void render(WardTotemBlockEntity be,float partial,PoseStack p,MultiBufferSource buffers,int light,int overlay){
        boolean powered=be.isPowered(); double age=(be.getLevel()==null?0:be.getLevel().getGameTime())+partial;
        var stone=buffers.getBuffer(RenderType.entitySolid(STONE));
        for(var b:model.boxes())WardMesh.texturedCube(stone,p,b.from(),b.to(),b.side(),b.top(),light);
        var runes=buffers.getBuffer(RenderType.entityCutoutNoCull(RUNES));
        runeBands(runes,p,powered?0xE5F2FF:0x6E7179,powered?LightTexture.FULL_BRIGHT:light);
        p.pushPose();p.translate(.5,Math.sin(age*.045)*model.floatAmplitude(),.5);p.mulPose(Axis.YP.rotationDegrees((float)(age*1.15)));
        var crystal=buffers.getBuffer(powered?RenderType.entityTranslucentEmissive(FACETS):RenderType.entityTranslucent(FACETS));
        int crystalLight=powered?LightTexture.FULL_BRIGHT:light;
        for(var c:model.crystals())crystal(crystal,p,powered,c.radius(),c.bottom(),c.lower(),c.upper(),c.top(),c.alpha(),crystalLight);
        if(powered){
            var rings=buffers.getBuffer(RenderType.entityTranslucentEmissive(WHITE));
            for(var r:model.rings())ring(rings,p,age*r.turnRate(),r.radius(),r.height(),r.tilt(),r.rgb(),r.alpha());
        }
        p.popPose();
    }
    private void runeBands(VertexConsumer v,PoseStack p,int color,int light){
        var runes=model.runes();
        for(double x:new double[]{.125,.735}) for(double z:new double[]{.125,.735}) for(int j=0;j<runes.count();j++){
            double y=runes.bottom()+j*runes.spacing(),h=runes.height(),outerZ=z<.5?z-.001:z+.141,outerX=x<.5?x-.001:x+.141;
            glyph(v,p,new Vec3(x+.017,y,outerZ),new Vec3(x+.017,y+h,outerZ),new Vec3(x+.123,y+h,outerZ),new Vec3(x+.123,y,outerZ),j,color,light);
            glyph(v,p,new Vec3(outerX,y,z+.017),new Vec3(outerX,y+h,z+.017),new Vec3(outerX,y+h,z+.123),new Vec3(outerX,y,z+.123),j+2,color,light);
        }
    }
    private static void glyph(VertexConsumer v,PoseStack p,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int glyph,int color,int light){
        float low=(glyph%4)*.25f,high=low+.25f;Vec3 n=b.subtract(a).cross(c.subtract(a)).normalize();
        WardMesh.vertex(v,p,a,0,high,n,light,color,255);WardMesh.vertex(v,p,b,0,low,n,light,color,255);
        WardMesh.vertex(v,p,c,1,low,n,light,color,255);WardMesh.vertex(v,p,d,1,high,n,light,color,255);
    }
    private static void crystal(VertexConsumer v,PoseStack p,boolean powered,double r,double bottom,double lo,double hi,double top,int alpha,int light){
        for(int i=0;i<8;i++){
            double a=i*Math.PI/4,b=(i+1)*Math.PI/4;
            Vec3 lowerA=new Vec3(Math.cos(a)*r,lo,Math.sin(a)*r),lowerB=new Vec3(Math.cos(b)*r,lo,Math.sin(b)*r);
            Vec3 upperA=new Vec3(Math.cos(a)*r,hi,Math.sin(a)*r),upperB=new Vec3(Math.cos(b)*r,hi,Math.sin(b)*r);
            int color=powered?(r<.15?0xBDEFFF:new int[]{0x9BDCFF,0x3C88DD,0x2263AF,0x74B5F0}[i%4]):new int[]{0x8D929A,0x777D85,0x636A72,0xA0A6AD}[i%4];
            WardMesh.quad(v,p,new Vec3(0,bottom,0),lowerA,lowerB,lowerB,light,color,alpha);
            WardMesh.quad(v,p,lowerA,upperA,upperB,lowerB,light,color,alpha);
            WardMesh.quad(v,p,upperB,upperA,new Vec3(0,top,0),new Vec3(0,top,0),light,color,alpha);
        }
    }
    private static void ring(VertexConsumer v,PoseStack p,double turn,double r,double y,double tilt,int color,int alpha){
        for(int i=0;i<48;i++){
            double a=i*Math.PI/24+turn,b=(i+1)*Math.PI/24+turn;
            Vec3 c=new Vec3(Math.cos(a)*r,y+Math.sin(a)*tilt,Math.sin(a)*r),d=new Vec3(Math.cos(b)*r,y+Math.sin(b)*tilt,Math.sin(b)*r);
            WardMesh.quad(v,p,c.add(0,-.008,0),d.add(0,-.008,0),d.add(0,.008,0),c.add(0,.008,0),LightTexture.FULL_BRIGHT,color,alpha);
        }
    }
    @Override public AABB getRenderBoundingBox(WardTotemBlockEntity be){
        var pos=be.getBlockPos();return new AABB(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+1,pos.getY()+WardTotemBlock.HEIGHT,pos.getZ()+1);
    }
    @Override public int getViewDistance(){return 64;}
}
