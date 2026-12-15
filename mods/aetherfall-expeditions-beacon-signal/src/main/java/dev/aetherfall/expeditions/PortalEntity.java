package dev.aetherfall.expeditions;

import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.registries.*;

public final class PortalEntity extends Entity {
    public static final DeferredRegister<EntityType<?>> TYPES=DeferredRegister.create(Registries.ENTITY_TYPE,ExpeditionMod.ID);
    public static final DeferredHolder<EntityType<?>,EntityType<PortalEntity>> TYPE=TYPES.register("expedition_portal",()->EntityType.Builder.<PortalEntity>of(PortalEntity::new,MobCategory.MISC).sized(1.7f,3.2f).clientTrackingRange(16).updateInterval(20).fireImmune().build(ExpeditionMod.ID+":expedition_portal"));
    private static final EntityDataAccessor<Integer> DIFFICULTY=SynchedEntityData.defineId(PortalEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ROLE=SynchedEntityData.defineId(PortalEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> REMAINING=SynchedEntityData.defineId(PortalEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> TITLE=SynchedEntityData.defineId(PortalEntity.class,EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> READY=SynchedEntityData.defineId(PortalEntity.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<String> PREPARATION=SynchedEntityData.defineId(PortalEntity.class,EntityDataSerializers.STRING);
    public UUID instance;
    public PortalEntity(EntityType<? extends PortalEntity> type,Level level){super(type,level);noPhysics=true;}
    @Override protected void defineSynchedData(SynchedEntityData.Builder b){b.define(DIFFICULTY,1);b.define(ROLE,0);b.define(REMAINING,0);b.define(TITLE,"");b.define(READY,false);b.define(PREPARATION,"");}
    public void setup(ExpeditionData.Instance i,int role){instance=i.id;entityData.set(ROLE,role);synchronize(i);}
    private void synchronize(ExpeditionData.Instance i){entityData.set(DIFFICULTY,i.difficulty);entityData.set(TITLE,i.retryRequested&&!i.retryStructure.isBlank()?i.retryStructure:i.structure);entityData.set(READY,i.open());entityData.set(PREPARATION,i.open()?"":ExpeditionService.preparationText(i));entityData.set(REMAINING,i.open()?(int)Math.max(0,(i.expires-System.currentTimeMillis())/1000):0);}
    public int difficulty(){return entityData.get(DIFFICULTY);}public int role(){return entityData.get(ROLE);}public int remaining(){return entityData.get(REMAINING);}public String title(){return entityData.get(TITLE);}
    public boolean ready(){return entityData.get(READY);}public String preparation(){return entityData.get(PREPARATION);}
    @Override public void tick(){
        super.tick();if(level().isClientSide){
            if(tickCount%4==0){double scale=role()==0?1.6:1.3,angle=random.nextDouble()*Math.PI*2;level().addParticle(net.minecraft.core.particles.ParticleTypes.END_ROD,getX()+Math.cos(angle)*scale*.48,getY()+scale+Math.sin(angle)*scale*.95,getZ(),0,.008,0);}
            return;
        }
        var i=instance==null?null:ExpeditionData.get(getServer()).instances.get(instance);
        if(i==null||!(i.open()||(role()==0&&i.showPreparationPortal()))){discard();return;}
        if(tickCount==1||tickCount%20==0||ready()!=i.open())synchronize(i);
        // Preparation portals are visible, but never expose an unfinished destination.
        if(!i.open()){
            if(tickCount%20==0)for(var player:level().getEntitiesOfClass(ServerPlayer.class,getBoundingBox().inflate(.3,0,.3)))
                player.displayClientMessage(net.minecraft.network.chat.Component.literal("Preparando dungeon · "+ExpeditionService.preparationText(i)+". A passagem ainda nao esta pronta."),true);
            return;
        }
        for(var player:level().getEntitiesOfClass(ServerPlayer.class,getBoundingBox().inflate(.1,0,.1)))if(Math.abs(player.getZ()-getZ())<.55)ExpeditionService.get(getServer()).use(player,this);
    }
    @Override protected void readAdditionalSaveData(CompoundTag t){if(t.hasUUID("Instance"))instance=t.getUUID("Instance");entityData.set(ROLE,t.getInt("Role"));entityData.set(DIFFICULTY,t.getInt("Difficulty"));entityData.set(TITLE,t.getString("Title"));entityData.set(READY,false);entityData.set(PREPARATION,"");}
    @Override protected void addAdditionalSaveData(CompoundTag t){if(instance!=null)t.putUUID("Instance",instance);t.putInt("Role",role());t.putInt("Difficulty",difficulty());t.putString("Title",title());}
    @Override public boolean isPickable(){return true;}
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount){return false;}
    // Match vanilla beacon reach; this is visual geometry, not blocks or chunk tickets.
    public int beamHeight(){return role()==0?1024:12;}
    public double beamOffsetY(){return role()==0?3.1:2.5;}
    @Override public net.minecraft.world.phys.AABB getBoundingBoxForCulling(){
        var body=getBoundingBox();
        return new net.minecraft.world.phys.AABB(body.minX,body.minY,body.minZ,body.maxX,
                Math.max(body.maxY,getY()+beamOffsetY()+beamHeight()),body.maxZ);
    }
    // A sky signal must remain visible when the camera is high above the gateway.
    // Vanilla beacons use horizontal distance too. Server tracking remains unchanged.
    @Override public boolean shouldRender(double cameraX,double cameraY,double cameraZ){
        double dx=getX()-cameraX,dz=getZ()-cameraZ;
        return shouldRenderAtSqrDistance(dx*dx+dz*dz);
    }
    @Override public boolean shouldRenderAtSqrDistance(double d){return d<256.0*256.0;}
}
