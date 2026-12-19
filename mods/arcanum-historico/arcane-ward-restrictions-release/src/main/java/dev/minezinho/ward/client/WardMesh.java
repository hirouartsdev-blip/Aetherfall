package dev.minezinho.ward.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

final class WardMesh {
    /** The barrier's unlit, unfogged format contains only position and color. */
    static void barrierVertex(VertexConsumer v,PoseStack p,Vec3 point,int rgb,int alpha){
        v.addVertex(p.last().pose(),(float)point.x,(float)point.y,(float)point.z)
            .setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha);
    }
    static void vertex(VertexConsumer v,PoseStack p,Vec3 point,float u,float t,Vec3 normal,int light,int rgb,int alpha){
        v.addVertex(p.last().pose(),(float)point.x,(float)point.y,(float)point.z)
            .setColor(rgb>>16&255,rgb>>8&255,rgb&255,alpha).setUv(u,t)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(p.last(),(float)normal.x,(float)normal.y,(float)normal.z);
    }
    static void quad(VertexConsumer v,PoseStack p,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int light,int rgb,int alpha){
        Vec3 n=b.subtract(a).cross(c.subtract(a)).normalize();
        vertex(v,p,a,0,0,n,light,rgb,alpha);vertex(v,p,b,0,1,n,light,rgb,alpha);
        vertex(v,p,c,1,1,n,light,rgb,alpha);vertex(v,p,d,1,0,n,light,rgb,alpha);
    }
    static void texturedQuad(VertexConsumer v,PoseStack p,Vec3 a,Vec3 b,Vec3 c,Vec3 d,float[] uv,int light,int rgb){
        Vec3 n=b.subtract(a).cross(c.subtract(a)).normalize();
        float u0=uv[0]/16,v0=uv[1]/16,u1=uv[2]/16,v1=uv[3]/16;
        vertex(v,p,a,u0,v1,n,light,rgb,255);vertex(v,p,b,u0,v0,n,light,rgb,255);
        vertex(v,p,c,u1,v0,n,light,rgb,255);vertex(v,p,d,u1,v1,n,light,rgb,255);
    }
    static void texturedCube(VertexConsumer v,PoseStack p,float[] f,float[] t,float[] side,float[] top,int light){
        Vec3 a=new Vec3(f[0],f[1],f[2]),b=new Vec3(t[0],f[1],f[2]),c=new Vec3(t[0],f[1],t[2]),d=new Vec3(f[0],f[1],t[2]);
        Vec3 e=new Vec3(f[0],t[1],f[2]),g=new Vec3(t[0],t[1],t[2]),h=new Vec3(f[0],t[1],t[2]),i=new Vec3(t[0],t[1],f[2]);
        texturedQuad(v,p,a,b,c,d,top,light,0xFFFFFF);texturedQuad(v,p,e,h,g,i,top,light,0xFFFFFF);
        texturedQuad(v,p,a,e,i,b,side,light,0xFFFFFF);texturedQuad(v,p,b,i,g,c,side,light,0xFFFFFF);
        texturedQuad(v,p,c,g,h,d,side,light,0xFFFFFF);texturedQuad(v,p,d,h,e,a,side,light,0xFFFFFF);
    }
    static void cube(VertexConsumer v,PoseStack p,double x0,double y0,double z0,double x1,double y1,double z1,int light,int rgb){
        Vec3 a=new Vec3(x0,y0,z0),b=new Vec3(x1,y0,z0),c=new Vec3(x1,y0,z1),d=new Vec3(x0,y0,z1);
        Vec3 e=new Vec3(x0,y1,z0),f=new Vec3(x1,y1,z0),g=new Vec3(x1,y1,z1),h=new Vec3(x0,y1,z1);
        quad(v,p,a,b,c,d,light,shade(rgb,.58),255);quad(v,p,e,h,g,f,light,rgb,255);
        quad(v,p,a,e,f,b,light,shade(rgb,.78),255);quad(v,p,b,f,g,c,light,shade(rgb,.67),255);
        quad(v,p,c,g,h,d,light,shade(rgb,.78),255);quad(v,p,d,h,e,a,light,shade(rgb,.67),255);
    }
    static int shade(int rgb,double f){return (int)((rgb>>16&255)*f)<<16|(int)((rgb>>8&255)*f)<<8|(int)((rgb&255)*f);}
    private WardMesh(){}
}
