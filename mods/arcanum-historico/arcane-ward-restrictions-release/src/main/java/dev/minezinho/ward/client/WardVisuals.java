package dev.minezinho.ward.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.minezinho.ward.WardMod;
import dev.minezinho.ward.WardNetwork;
import dev.minezinho.ward.WardShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Invisible away from travelers; smooth local patches give early approach warnings and impact flashes. */
public final class WardVisuals {
    private static final ResourceLocation MOTE=ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID,"textures/misc/mana_mote.png");
    private static List<WardNetwork.Shape> wards=List.of();
    private record Approach(WardNetwork.Shape ward,Vec3 point,double localRadius){}
    private static List<Approach> approaches=List.of();
    private static final Vec3[] AXES={new Vec3(1,0,0),new Vec3(-1,0,0),new Vec3(0,1,0),new Vec3(0,-1,0),new Vec3(0,0,1),new Vec3(0,0,-1)};
    private record Hit(WardNetwork.Impact packet,long born){}
    private static final class Stream {
        WardNetwork.Transfer packet;
        final long born;
        long updated,stopped=-1;
        Stream(WardNetwork.Transfer packet,long now){this.packet=packet;born=updated=now;}
    }
    private static final List<Hit> hits=new ArrayList<>();
    private static final List<Stream> streams=new ArrayList<>();
    private static Object world;
    private static long syncAt;
    private static final Vec3[] UNIT_SPHERE=unitSphere();
    private static PreviewState preview;
    private record PreviewState(BlockPos ward,Vec3 center,WardShape shape,Vec3[] vertices,Vec3[] normals,int[] colors,long deadline){}
    private static void reset(){
        var mc=Minecraft.getInstance();
        if(world!=mc.level){world=mc.level;wards=List.of();approaches=List.of();hits.clear();streams.clear();syncAt=0;preview=null;}
    }
    /** A private, temporary area preview. Scaled vertices are cached once, with no per-frame packets. */
    public static void preview(WardNetwork.Preview packet){
        reset();var mc=Minecraft.getInstance();
        if(mc.level==null||!mc.level.dimension().location().equals(packet.dimension())||!finite(packet.center())
            ||!valid(packet.shape())||packet.durationSeconds()!=30)return;
        preview=buildPreview(packet.ward(),packet.center(),packet.shape(),System.nanoTime()+packet.durationSeconds()*1_000_000_000L);
    }
    private static PreviewState buildPreview(BlockPos ward,Vec3 center,WardShape shape,long deadline){
        Vec3[] vertices=new Vec3[UNIT_SPHERE.length],normals=new Vec3[UNIT_SPHERE.length];int[] colors=new int[UNIT_SPHERE.length];
        for(int i=0;i<vertices.length;i++){
            vertices[i]=center.add(shape.unitToWorld(UNIT_SPHERE[i]));
            normals[i]=shape.normal(center,vertices[i]);
            colors[i]=blend(0x2624AB,0x6622C8,(UNIT_SPHERE[i].y+1)*.5);
        }
        return new PreviewState(ward,center,shape,vertices,normals,colors,deadline);
    }
    public static boolean hasPreview(){return preview!=null&&preview.deadline()-System.nanoTime()>0;}
    private static void refreshPreview(BlockPos ward,Vec3 center,WardShape shape){
        if(preview==null||!preview.ward().equals(ward))return;
        if(!hasPreview()){preview=null;return;}
        if(finite(center)&&valid(shape)&&(!preview.center().equals(center)||!preview.shape().equals(shape)))
            preview=buildPreview(ward,center,shape,preview.deadline());
    }
    /** Private views include inactive wards too, so changing a paused ward updates its visible preview. */
    public static void view(WardNetwork.View packet){
        reset();var mc=Minecraft.getInstance();
        if(mc.level==null||!mc.level.dimension().location().equals(packet.dimension()))return;
        refreshPreview(packet.pos(),dev.minezinho.ward.WardBlocks.crystalPosition(packet.pos()),packet.shape());
    }
    public static void geometry(WardNetwork.Geometry p){
        reset();var mc=Minecraft.getInstance();if(mc.level==null||!mc.level.dimension().location().equals(p.dimension()))return;
        wards=p.shapes().stream().filter(s->finite(s.center())&&valid(s.shape())).limit(128).toList();
        approaches=List.of();
        for(var ward:wards)refreshPreview(ward.pos(),ward.center(),ward.shape());
        // Missing active geometry also means paused/unfunded/out-of-range, so it does not cancel a private preview.
        syncAt=mc.level.getGameTime();
    }
    public static void impact(WardNetwork.Impact p){
        reset();var mc=Minecraft.getInstance();if(mc.level==null||!mc.level.dimension().location().equals(p.dimension()))return;
        if(!finite(p.center())||!finite(p.point())||!valid(p.shape())||!Float.isFinite(p.strength()))return;
        // A moving entity can touch the same point repeatedly; merge the flash instead of stacking transparency.
        hits.removeIf(h->h.packet.ward().equals(p.ward())&&h.packet.point().distanceToSqr(p.point())<4);
        if(hits.size()>=24)hits.removeFirst();hits.add(new Hit(p,mc.level.getGameTime()));
    }
    public static void transfer(WardNetwork.Transfer p){
        reset();var mc=Minecraft.getInstance();if(mc.level==null||!mc.level.dimension().location().equals(p.dimension()))return;
        if(!finite(p.source())||!finite(p.target())||p.source().distanceToSqr(p.target())>24*24||!Float.isFinite(p.amount())||p.amount()<0)return;
        if(p.amount()==0){stopTransfer(p.donor());return;}
        long now=mc.level.getGameTime();
        for(Stream s:streams)if(s.packet.donor().equals(p.donor())&&s.stopped<0){s.packet=p;s.updated=now;return;}
        streams.removeIf(s->s.packet.donor().equals(p.donor()));
        if(streams.size()>=32)streams.removeFirst();streams.add(new Stream(p,now));
    }
    public static void stopTransfer(UUID donor){
        var mc=Minecraft.getInstance();if(mc.level==null)return;
        for(Stream s:streams)if(s.packet.donor().equals(donor)&&s.stopped<0)s.stopped=mc.level.getGameTime();
    }
    public static void tick(ClientTickEvent.Post e){
        reset();var mc=Minecraft.getInstance();if(mc.level==null)return;long now=mc.level.getGameTime();
        if(preview!=null&&!hasPreview())preview=null;
        hits.removeIf(h->now-h.born>30);
        // Missing refreshes also stop a disconnected or exhausted caster without a permanent trail.
        for(Stream s:streams)if(s.stopped<0&&now-s.updated>13)s.stopped=now;
        streams.removeIf(s->s.stopped>=0&&now-s.stopped>=3);
        if(now-syncAt>100)wards=List.of();
        // Find nearby shell points once per client tick, including the short side of a flattened ward.
        // The render path still measures its current camera against a real surface point to keep the 15-block cap strict.
        Vec3 camera=mc.gameRenderer.getMainCamera().getPosition();
        var next=new ArrayList<Approach>();
        for(var ward:wards){
            if(!ward.shape().bounds(ward.center()).inflate(WardApproachMath.MAX_WARNING).contains(camera))continue;
            Vec3 point=nearbySurface(ward.shape(),ward.center(),camera);
            double localRadius=point.distanceTo(ward.center());
            if(point.distanceToSqr(camera)<=WardApproachMath.MAX_WARNING*WardApproachMath.MAX_WARNING)
                next.add(new Approach(ward,point,localRadius));
        }
        approaches=List.copyOf(next);
    }
    public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        Vec3 camera=e.getCamera().getPosition();var p=e.getPoseStack();
        double time=mc.level.getGameTime()+e.getPartialTick().getGameTimeDeltaPartialTick(false);
        var type=WardRenderTypes.BARRIER;var buffers=mc.renderBuffers().bufferSource();var v=buffers.getBuffer(type);
        p.pushPose();p.translate(-camera.x,-camera.y,-camera.z);
        try{
            int budget=8;
            // Automatic work is bounded; the requested full rounded shell is transformed and cached once.
            boolean showingPreview=hasPreview();
            if(showingPreview){
                double fade=Math.clamp((preview.deadline()-System.nanoTime())/1_000_000_000.0,0,1);
                // Keep a strong saturated body even when viewed straight on from the center.
                // The geometric normal gives a bright rim for both sides of a deformed shell.
                // Use scalars here: the cached mesh does not allocate vectors every frame.
                for(int i=0;i<preview.vertices().length;i++){
                    Vec3 point=preview.vertices()[i],normal=preview.normals()[i];
                    double dx=camera.x-point.x,dy=camera.y-point.y,dz=camera.z-point.z;
                    double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
                    double facing=distance<1e-6?1:Math.clamp(Math.abs(normal.x*dx+normal.y*dy+normal.z*dz)/distance,0,1);
                    double rim=(1-facing)*(1-facing);
                    int rgb=blend(preview.colors()[i],0x9451F4,rim);
                    int alpha=(int)Math.round((165+77*rim)*fade);
                    WardMesh.barrierVertex(v,p,point,rgb,alpha);
                }
            }
            for(var approach:approaches){
                var ward=approach.ward();
                if(showingPreview&&preview.ward().equals(ward.pos()))continue;
                Vec3 direction=approach.point().subtract(ward.center()).normalize();
                if(direction.lengthSqr()<.5)continue;
                double localRadius=approach.localRadius();
                double warningDistance=WardApproachMath.warningDistance(localRadius);
                double gap=camera.distanceTo(approach.point());
                if(gap>=warningDistance||budget<=0)continue;
                int alpha=WardApproachMath.proximityAlpha(gap,warningDistance);if(alpha<2)continue;
                patch(v,p,ward.center(),ward.shape(),direction,WardApproachMath.patchRadius(localRadius,gap),alpha,time);budget--;
            }
            for(int i=hits.size()-1;i>=0&&budget>0;i--){
                Hit h=hits.get(i);double age=time-h.born;
                if(showingPreview&&preview.ward().equals(h.packet.ward()))continue;
                if(age<0||age>30||h.packet.point().distanceToSqr(camera)>96*96)continue;
                double fade=Math.sin(Math.min(1,age/4)*Math.PI/2)*Math.pow(1-age/30,1.4);
                Vec3 direction=h.packet.point().subtract(h.packet.center()).normalize();
                patch(v,p,h.packet.center(),h.packet.shape(),direction,Math.min(h.packet.shape().radius(direction)*.3,2.5+Math.min(6,age*.23)),(int)(220*fade),time);budget--;
            }
            buffers.endBatch(type);
            var moteType=WardRenderTypes.manaMotes(MOTE);var motes=buffers.getBuffer(moteType);
            int moteBudget=160,channelBudget=16;
            for(Stream s:streams){
                if(moteBudget<=0||channelBudget--<=0)break;
                if(s.packet.source().distanceToSqr(camera)>64*64&&s.packet.target().distanceToSqr(camera)>64*64)continue;
                moteBudget-=manaMotes(motes,p,s,camera,time,e.getPartialTick().getGameTimeDeltaPartialTick(false),moteBudget);
            }
            buffers.endBatch(moteType);
        }finally{p.popPose();}
    }
    /** Bounded closest-point improvement, with every candidate lying on the actual rounded shell. */
    private static Vec3 nearbySurface(WardShape shape,Vec3 center,Vec3 camera){
        Vec3 point=shape.surface(center,camera);double best=point.distanceToSqr(camera);
        // Poles also find a low ceiling/floor when the viewer is near the center of a wide ward.
        for(Vec3 axis:AXES){
            Vec3 candidate=center.add(shape.unitToWorld(axis));double distance=candidate.distanceToSqr(camera);
            if(distance<best){point=candidate;best=distance;}
        }
        for(int iteration=0;iteration<8;iteration++){
            Vec3 normal=shape.normal(center,point),delta=camera.subtract(point);
            Vec3 tangent=delta.subtract(normal.scale(delta.dot(normal)));
            if(tangent.lengthSqr()<1.0e-10)break;
            boolean improved=false;double step=1;
            for(int attempt=0;attempt<3;attempt++,step*=.5){
                Vec3 candidate=shape.surface(center,point.add(tangent.scale(step)));
                double distance=candidate.distanceToSqr(camera);
                if(distance+1.0e-10<best){point=candidate;best=distance;improved=true;break;}
            }
            if(!improved)break;
        }
        return point;
    }
    private static Vec3[] unitSphere(){
        final int latitude=48,longitude=96;Vec3[] points=new Vec3[latitude*longitude*4];int index=0;
        for(int y=0;y<latitude;y++)for(int x=0;x<longitude;x++){
            points[index++]=spherePoint(y,x,latitude,longitude);
            points[index++]=spherePoint(y+1,x,latitude,longitude);
            points[index++]=spherePoint(y+1,x+1,latitude,longitude);
            points[index++]=spherePoint(y,x+1,latitude,longitude);
        }
        return points;
    }
    private static Vec3 spherePoint(int y,int x,int latitude,int longitude){
        double a=-Math.PI/2+y*Math.PI/latitude,b=x*Math.PI*2/longitude;
        return new Vec3(Math.cos(a)*Math.cos(b),Math.sin(a),Math.cos(a)*Math.sin(b));
    }
    private static void patch(VertexConsumer v,PoseStack p,Vec3 center,WardShape shape,Vec3 direction,double size,int alpha,double time){
        if(alpha<2)return;
        Vec3 anchor=shape.surface(center,center.add(direction)),normal=shape.normal(center,anchor);
        Vec3 tangent=normal.cross(Math.abs(normal.y)>.9?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
        Vec3 bitangent=normal.cross(tangent).normalize();
        final int cells=16;
        // Project each local surface point onto the same rounded shape used by server collision.
        for(int i=0;i<cells;i++)for(int j=0;j<cells;j++){
            patchVertex(v,p,center,shape,anchor,tangent,bitangent,size,2.0*i/cells-1,2.0*j/cells-1,alpha,time);
            patchVertex(v,p,center,shape,anchor,tangent,bitangent,size,2.0*(i+1)/cells-1,2.0*j/cells-1,alpha,time);
            patchVertex(v,p,center,shape,anchor,tangent,bitangent,size,2.0*(i+1)/cells-1,2.0*(j+1)/cells-1,alpha,time);
            patchVertex(v,p,center,shape,anchor,tangent,bitangent,size,2.0*i/cells-1,2.0*(j+1)/cells-1,alpha,time);
        }
    }
    private static void patchVertex(VertexConsumer v,PoseStack p,Vec3 center,WardShape shape,Vec3 anchor,Vec3 t,Vec3 b,double size,double x,double y,int alpha,double time){
        double radial=Math.sqrt(x*x+y*y),edge=Math.max(0,1-radial*radial);
        Vec3 point=shape.surface(center,anchor.add(t.scale(x*size)).add(b.scale(y*size)));
        double shimmer=.97+.03*Math.sin(time*.07+x*4-y*3);
        int rgb=blend(0x5423CD,0x8C42E4,Math.clamp(radial,0,1));
        WardMesh.barrierVertex(v,p,point,rgb,(int)(alpha*edge*shimmer));
    }
    /** Tiny client-only luminous motes converge from the donor's body into the aimed crystal. */
    private static int manaMotes(VertexConsumer v,PoseStack p,Stream stream,Vec3 camera,double time,float partial,int budget){
        var mc=Minecraft.getInstance();var packet=stream.packet;
        var donor=mc.level.getPlayerByUUID(packet.donor());
        Vec3 a=donor==null?packet.source():donor.getPosition(partial).add(0,donor.getBbHeight()*.65,0);
        Vec3 b=packet.target(),direction=b.subtract(a).normalize();double length=a.distanceTo(b);
        if(length<.1)return 0;
        Vec3 lateral=direction.cross(new Vec3(0,1,0)).normalize();if(lateral.lengthSqr()<.01)lateral=new Vec3(1,0,0);
        double travel=Math.clamp(length*2,9,32),age=time-stream.born;
        double fade=Math.min(1,age/2)*(stream.stopped<0?1:Math.max(0,1-(time-stream.stopped)/3));
        int count=Math.min(budget,(int)Math.clamp(length*1.5+7,8,20)),drawn=0;
        double seed=(packet.donor().getLeastSignificantBits()&65535)*.001;
        for(int i=0;i<count;i++){
            double offset=i*travel/count,u=((age+offset)%travel)/travel;
            // A newly opened channel fills from the body, rather than popping particles at its far end.
            if(age<travel&&u>age/travel)continue;
            double swirl=u*5.5+i*2.39996+seed,spread=.19*(1-u);
            Vec3 point=a.lerp(b,u).add(lateral.scale(Math.sin(swirl)*spread))
                .add(0,Math.sin(u*Math.PI)*.24+Math.cos(swirl)*spread*.8,0);
            double pulse=.86+.14*Math.sin(time*.19+i),size=(.038+.016*Math.sin(i*1.7+seed)*Math.sin(i*1.7+seed))*pulse;
            int alpha=(int)(215*fade*Math.min(1,(1-u)*7));
            if(alpha<2)continue;
            billboard(v,p,point,camera,size,packet.rgb(),alpha);
            billboard(v,p,point,camera,size*.38,blend(packet.rgb(),0xFFFFFF,.55),Math.min(255,alpha+25));
            drawn++;
        }
        return drawn;
    }
    private static void billboard(VertexConsumer v,PoseStack p,Vec3 center,Vec3 camera,double size,int rgb,int alpha){
        Vec3 normal=camera.subtract(center).normalize(),right=normal.cross(new Vec3(0,1,0)).normalize();
        if(right.lengthSqr()<.01)right=new Vec3(1,0,0);
        Vec3 up=right.cross(normal).normalize().scale(size);right=right.scale(size);
        WardMesh.quad(v,p,center.subtract(right).subtract(up),center.subtract(right).add(up),center.add(right).add(up),center.add(right).subtract(up),LightTexture.FULL_BRIGHT,rgb,alpha);
    }
    private static int blend(int a,int b,double f){return (int)((a>>16&255)*(1-f)+(b>>16&255)*f)<<16|(int)((a>>8&255)*(1-f)+(b>>8&255)*f)<<8|(int)((a&255)*(1-f)+(b&255)*f);}
    private static boolean finite(Vec3 v){return Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z);}
    private static boolean valid(WardShape shape){
        return shape!=null&&extent(shape.east())&&extent(shape.west())&&extent(shape.up())&&extent(shape.down())&&extent(shape.south())&&extent(shape.north());
    }
    private static boolean extent(double value){return Double.isFinite(value)&&value>=1&&value<=4096;}
    private WardVisuals(){}
}
