package dev.aetherfall.rewards;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.level.PistonEvent;
import java.util.*;
/** Portable unopened Aquamirae rewards retain their dungeon provenance without spending a unit. */
public final class DeferredRewards {
    public static final String ORIGIN="aetherfall_rewards:origin_dungeon_v1";
    public static final ThreadLocal<UUID> FORCED=new ThreadLocal<>();
    private record Move(BlockPos from,BlockPos to,UUID origin){}
    private static final Map<MinecraftServer,Map<String,List<Move>>> PENDING=new WeakHashMap<>();
    private DeferredRewards(){}
    public static boolean carrier(ItemStack stack){String id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();if(id.equals("born_in_chaos_v1:creepy_gift")||id.equals("born_in_chaos_v1:krampuss_bag"))return true;for(Class<?> c=stack.getItem().getClass();c!=null;c=c.getSuperclass())if(c.getName().equals("dev.obscuria.aquamirae.common.item.StashItem"))return true;return false;}
    public static UUID binding(ItemStack stack){var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();if(!tag.contains(ORIGIN))return null;try{return UUID.fromString(tag.getString(ORIGIN));}catch(Exception ex){return new UUID(0,0);}}
    public static UUID origin(RewardEngine engine,ServerLevel level,Vec3 position){
        if(FORCED.get()!=null)return FORCED.get();if(position==null)return null;
        var bound=engine.ledger().location(level.dimension().location().toString(),BlockPos.containing(position).asLong());if(bound.isPresent())return bound.get();
        var region=engine.ledger().resolve(level.dimension().location().toString(),position.x,position.y,position.z);if(region.isEmpty()){ExternalExpeditions.prepare(engine,level,position);region=engine.ledger().resolve(level.dimension().location().toString(),position.x,position.y,position.z);}return region.map(BudgetJournal.Region::id).orElse(null);
    }
    public static ItemStack bind(RewardEngine engine,ItemStack stack,ServerLevel level,Vec3 position){
        if(!carrier(stack)||binding(stack)!=null)return stack;UUID id=origin(engine,level,position);
        if(id==null&&level.dimension().location().toString().equals("aetherfall_expeditions:void")&&net.neoforged.fml.ModList.get().isLoaded("aetherfall_expeditions"))id=new UUID(0,0);
        if(id==null)return stack;
        UUID boundId=id;
        var result=stack.copy();CustomData.update(DataComponents.CUSTOM_DATA,result,t->t.putString(ORIGIN,boundId.toString()));return result;
    }
    public static void placed(ServerLevel level,BlockPos position,UUID id){var engine=AetherfallRewards.engine(level.getServer());if(engine==null)return;
        if(id==null){var region=engine.ledger().resolve(level.dimension().location().toString(),position.getX()+.5,position.getY()+.5,position.getZ()+.5);if(region.isEmpty()){ExternalExpeditions.prepare(engine,level,position.getCenter());region=engine.ledger().resolve(level.dimension().location().toString(),position.getX()+.5,position.getY()+.5,position.getZ()+.5);}id=region.map(BudgetJournal.Region::id).orElse(null);}try{engine.ledger().bindLocation(level.dimension().location().toString(),position.asLong(),id);}catch(Exception ex){throw new IllegalStateException("Unable to persist unopened reward provenance",ex);}}
    public static boolean ownedCarrier(net.minecraft.world.entity.LivingEntity entity){return entity instanceof net.minecraft.world.entity.OwnableEntity own&&own.getOwnerUUID()!=null||entity instanceof net.minecraft.world.entity.animal.horse.AbstractHorse horse&&horse.isTamed();}
    public static void beforePiston(PistonEvent.Pre event){
        if(!(event.getLevel() instanceof ServerLevel level)||event.isCanceled())return;var engine=AetherfallRewards.engine(level.getServer());if(engine==null)return;
        var helper=event.getStructureHelper();if(helper==null||!helper.resolve())return;List<Move> moves=new ArrayList<>();var direction=event.getPistonMoveType().isExtend?event.getDirection():event.getDirection().getOpposite();
        for(var pos:helper.getToPush())if(carrier(level.getBlockState(pos).getBlock().asItem().getDefaultInstance()))moves.add(new Move(pos.immutable(),pos.relative(direction),origin(engine,level,pos.getCenter())));
        if(!moves.isEmpty())PENDING.computeIfAbsent(level.getServer(),s->new HashMap<>()).put(level.dimension().location()+"#"+event.getPos().asLong(),moves);
    }
    public static void afterPiston(PistonEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level))return;var pending=PENDING.get(level.getServer());if(pending==null)return;var moves=pending.remove(level.dimension().location()+"#"+event.getPos().asLong());if(moves==null)return;
        // Keep historical origins at old positions until a new placement overwrites them; crash rollback cannot lose provenance.
        for(var move:moves)placed(level,move.to(),move.origin());
    }
    static void clear(MinecraftServer server){PENDING.remove(server);}
}
