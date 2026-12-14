package dev.aetherfall.expeditions;

import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.*;
import com.mojang.logging.LogUtils;
import net.neoforged.fml.ModList;

public final class ExpeditionService {
    public static final ResourceKey<Level> VOID=ResourceKey.create(Registries.DIMENSION,ResourceLocation.fromNamespaceAndPath(ExpeditionMod.ID,"void"));
    public static final ThreadLocal<Boolean> AUTHORIZED=ThreadLocal.withInitial(()->false);
    private static final Map<MinecraftServer,ExpeditionService> SERVICES=new WeakHashMap<>();
    private static final TicketType<ChunkPos> WORK=TicketType.create("expedition_work",Comparator.comparingLong(ChunkPos::toLong),1200);
    private final MinecraftServer server;
    private final ExpeditionData data;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"Expedition native planner");t.setDaemon(true);return t;});
    private final Map<UUID,CompletableFuture<NativeAdapter.Plan>> plans=new HashMap<>();
    private final Map<UUID,StructureStart> starts=new HashMap<>();
    private final Map<UUID,SafeRoute> scans=new HashMap<>();
    private final Map<UUID,Long> cooldown=new HashMap<>();
    private final Set<UUID> unarmed=new HashSet<>();
    private boolean busy;
    private CompletableFuture<Void> originLoading;
    private final List<ChunkPos> originTickets=new ArrayList<>();
    private UUID originPlayer;
    private int originX,originZ,originAttempts;
    private long originStarted;
    private ExpeditionService(MinecraftServer s){server=s;data=ExpeditionData.get(s);}
    public static ExpeditionService get(MinecraftServer s){return SERVICES.computeIfAbsent(s,ExpeditionService::new);}
    public static void stop(MinecraftServer s){var v=SERVICES.remove(s);if(v!=null){v.releaseOrigin();v.worker.shutdownNow();}RareLoot.clearCache();}
    public static ExpeditionData.Instance at(MinecraftServer server,BlockPos pos){return ExpeditionData.get(server).instances.values().stream().filter(i->i.contains(pos)).findFirst().orElse(null);}
    public ExpeditionData.Instance testPortal(ServerPlayer player,int difficulty){
        if(player.level()!=server.overworld())throw new IllegalArgumentException("Use o comando no mundo normal, sobre um piso seguro.");
        var current=data.instances.values().stream().filter(ExpeditionData.Instance::active).findFirst();
        var available=availableStructures();String preferred=available.contains("dungeons_arise:bandit_towers")?"dungeons_arise:bandit_towers":available.stream().findFirst().orElseThrow(()->new IllegalStateException("Nenhuma dungeon compativel instalada."));
        var i=createManual(current.map(v->v.structure).orElse(preferred),difficulty,player.blockPosition(),player.getUUID());
        // The test shortcut uses the validated tower layout instead of perpetually retrying an
        // older unopened Dungeon Crawl plan. An already-open expedition keeps its original route.
        if(i.opened==0&&!i.structure.equals(preferred)){
            i.retryStructure=preferred;if(i.preparing())close(i,"Substituicao da preparacao para teste");
            i.retryRequested=true;data.setDirty();ensurePortals(i);
        }
        return i;
    }
    public ExpeditionData.Instance createManual(String structure,int difficulty,BlockPos origin,UUID requester){
        if(!SafeRoute.safe(server.overworld(),origin)||!SafeRoute.air(server.overworld(),origin.above(3)))throw new IllegalArgumentException("Fique sobre chao firme, com espaco livre acima.");
        var existing=data.instances.values().stream().filter(ExpeditionData.Instance::active)
            .filter(i->i.structure.equals(structure)&&(i.requester==null||Objects.equals(i.requester,requester)||i.origin.distSqr(origin)<64)).findFirst();
        if(existing.isPresent()){
            var i=existing.get();
            if(i.open()){ensurePortals(i);return i;}
            if(i.cleanupBlocked||i.opened!=0||!i.visitors.isEmpty())throw new IllegalStateException("Uma expedicao esta encerrando. Consulte /expedicao status.");
            if(!i.origin.equals(origin))discardOutside(i);
            i.origin=origin.immutable();i.manualPortal=true;i.requester=requester;
            if(!i.preparing())i.retryRequested=true;
            data.setDirty();ensurePortals(i);return i;
        }
        var i=create(structure,difficulty,origin);i.manualPortal=true;i.requester=requester;data.setDirty();ensurePortals(i);return i;
    }
    public static String preparationText(ExpeditionData.Instance i){
        return switch(i.state){
            case PREPARING->"Planejando salas";
            case PLACING,POSTPROCESS->{int total=NativeAdapter.chunks(i).size();yield (i.state==ExpeditionData.State.PLACING?"Montando salas: ":"Preparando baus: ")+Math.min(100,i.cursor*100/Math.max(1,total))+"%";}
            case SCANNING->"Verificando caminho e saidas";
            case CLOSING->"Encerrando tentativa anterior; nova tentativa na fila";
            case CLEANING->"Limpando tentativa anterior: "+Math.min(100,i.cursor*100/Math.max(1,NativeAdapter.chunks(i).size()))+"%; nova tentativa na fila";
            default->"Pronto";
        };
    }
    private void discardOutside(ExpeditionData.Instance i){
        var level=server.overworld();var uuid=UUID.nameUUIDFromBytes((i.id+"/portal/0").getBytes(StandardCharsets.UTF_8));
        var entity=level.getEntity(uuid);if(entity!=null)entity.discard();
        var chunk=new ChunkPos(i.origin);level.getChunkSource().removeRegionTicket(WORK,chunk,2,chunk);
    }
    public ExpeditionData.Instance create(String structure,int difficulty,BlockPos origin){
        if(!NativeAdapter.supported(structure))throw new IllegalArgumentException("Adaptador ainda nao validado: "+structure);
        if(data.instances.values().stream().filter(ExpeditionData.Instance::active).count()>=ExpeditionConfig.MAX_ACTIVE.get())throw new IllegalStateException("Limite global de expedicoes atingido");
        if(difficulty<1||difficulty>4)throw new IllegalArgumentException("Dificuldade entre 1 e 4");
        if(server.getLevel(VOID)==null)throw new IllegalStateException("Dimensao de expedicoes indisponivel");
        if(!SafeRoute.safe(server.overworld(),origin)||!SafeRoute.air(server.overworld(),origin.above(3)))throw new IllegalArgumentException("Origem sem piso e espaco seguros");
        if(data.nextIndex>=16_777_216)throw new IllegalStateException("Limite de regioes persistentes atingido");
        var i=new ExpeditionData.Instance();i.structure=structure;i.difficulty=difficulty;i.origin=origin;i.index=data.nextIndex++;data.instances.put(i.id,i);data.setDirty();
        LogUtils.getLogger().info("Expedition {} preparing {} difficulty {}",i.id,structure,difficulty);return i;
    }
    public void tick(){
        var level=server.getLevel(VOID);if(level==null)return;
        for(var i:new ArrayList<>(data.instances.values())){
            try {
                if(server.getTickCount()%60==0&&i.bounds!=null&&(i.state==ExpeditionData.State.PLACING||i.state==ExpeditionData.State.POSTPROCESS||i.state==ExpeditionData.State.SCANNING)){
                    var chunks=NativeAdapter.chunks(i);int limit=i.state==ExpeditionData.State.PLACING?Math.min(i.cursor,chunks.size()):chunks.size();for(int n=0;n<limit;n++)level.getChunkSource().addRegionTicket(WORK,chunks.get(n),2,chunks.get(n));
                }
                if(i.state==ExpeditionData.State.OPEN){if(!i.open())close(i,"Prazo encerrado");else if(server.getTickCount()%20==0)maintain(i);}
                if(i.showPreparationPortal()&&server.getTickCount()%20==0)ensurePortals(i);
                if(i.state==ExpeditionData.State.CLOSING)evacuate(i);
                if(!busy && (i.state==ExpeditionData.State.PREPARING||i.state==ExpeditionData.State.PLACING||i.state==ExpeditionData.State.POSTPROCESS||i.state==ExpeditionData.State.SCANNING||i.state==ExpeditionData.State.CLEANING)){
                    busy=true;work(level,i);
                }
            }catch(Throwable e){
                boolean firstFailure=i.error.isEmpty();
                LogUtils.getLogger().error("Expedition {} failed",i.id,e);i.cleanupBlocked=i.state==ExpeditionData.State.CLEANING||i.state==ExpeditionData.State.CLOSING;i.error=e.toString();
                if(firstFailure)server.getPlayerList().broadcastSystemMessage(Component.literal(
                    i.cleanupBlocked?"A recuperacao da expedicao foi interrompida. A area foi preservada; consulte /expedicao status."
                    :"Falha ao preparar "+NativeAdapter.displayName(i.structure)+". O portal nao abriu; a tentativa foi cancelada. Consulte /expedicao status."),false);
                // Cleanup/migration failures keep the region intact for an administrator.
                if(i.state==ExpeditionData.State.CLEANING)i.state=ExpeditionData.State.CLOSING;
                else if(i.bounds!=null)close(i,"Falha de preparacao");else {i.state=ExpeditionData.State.FAILED;discardOutside(i);plans.remove(i.id);}
                data.setDirty();
            }
        }
        busy=false;
        if(server.getTickCount()%20==0){guardPlayers();schedule();}
    }
    private void work(ServerLevel level,ExpeditionData.Instance i){
        switch(i.state){
            case PREPARING->{
                var future=plans.computeIfAbsent(i.id,k->CompletableFuture.supplyAsync(()->NativeAdapter.plan(level,i),worker));
                if(future.isDone()){var p=future.join();i.plan=p.tag();i.bounds=p.bounds();i.cursor=0;i.state=ExpeditionData.State.PLACING;plans.remove(i.id);data.setDirty();}
            }
            case PLACING->{
                var chunks=NativeAdapter.chunks(i);
                if(i.cursor<chunks.size()){
                    var chunk=chunks.get(i.cursor);hold(level,chunk);NativeAdapter.place(level,i,starts.computeIfAbsent(i.id,k->NativeAdapter.restore(level,i)),chunk);i.cursor++;data.setDirty();
                }else{i.state=ExpeditionData.State.POSTPROCESS;i.cursor=0;starts.remove(i.id);data.setDirty();}
            }
            case POSTPROCESS->{
                var chunks=NativeAdapter.chunks(i);if(i.cursor<chunks.size()){
                    var pos=chunks.get(i.cursor++);hold(level,pos);var chunk=level.getChunk(pos.x,pos.z);chunk.postProcessGeneration();
                    for(var be:new ArrayList<>(chunk.getBlockEntities().values())){
                        noobanidus.mods.lootr.common.block.entity.BlockEntityTicker.addEntity(be,level,pos);
                        // Unrandomized template containers have no future roll to intercept. Remove unbudgeted
                        // rare template rewards before opening; generated Lootr/loot-table rewards use the ledger.
                        if(be instanceof net.minecraft.world.Container c && !(be instanceof noobanidus.mods.lootr.common.api.data.blockentity.ILootrBlockEntity)
                            && (!(be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity r)||r.getLootTable()==null)){
                            RareLoot.container(level,be.getBlockPos(),c);
                            be.getPersistentData().putBoolean("aetherfall_rare_filtered",true);be.setChanged();
                        }
                    }
                    data.setDirty();
                }else{i.state=ExpeditionData.State.SCANNING;data.setDirty();}
            }
            case SCANNING->{
                if(scans.computeIfAbsent(i.id,k->new SafeRoute(level,i)).step(ExpeditionConfig.BLOCKS_PER_TICK.get())){
                    i.opened=System.currentTimeMillis();i.expires=i.opened+ExpeditionConfig.DURATION.get()*60000L;i.state=ExpeditionData.State.OPEN;scans.remove(i.id);persist();
                    for(var pos:NativeAdapter.chunks(i))level.getChunkSource().removeRegionTicket(WORK,pos,2,pos);ensurePortals(i);
                    server.getPlayerList().broadcastSystemMessage(Component.literal("Uma expedição abriu: "+NativeAdapter.displayName(i.structure)+" · dificuldade "+i.difficulty+" · portal em "+i.origin.toShortString()),false);
                    LogUtils.getLogger().info("Expedition {} open until {} entry {} final {}",i.id,i.expires,i.entry,i.end);
                }
            }
            case CLEANING->clean(level,i);
            default->{}
        }
    }
    private static void hold(ServerLevel level,ChunkPos pos){level.getChunkSource().addRegionTicket(WORK,pos,2,pos);level.getChunk(pos.x,pos.z);}
    private void maintain(ExpeditionData.Instance i){
        ensurePortals(i);long seconds=(i.expires-System.currentTimeMillis())/1000;
        int[] thresholds={900,300,60};for(int n=0;n<3;n++)if(seconds<=thresholds[n] && (i.warnings&(1<<n))==0){i.warnings|=1<<n;data.setDirty();for(var p:server.getPlayerList().getPlayers())if(i.id.equals(data.assignments.get(p.getUUID())))p.sendSystemMessage(Component.literal("Expedicao: restam "+thresholds[n]/60+" minuto(s). Retorne antes do fechamento."));}
    }
    public void ensurePortals(ExpeditionData.Instance i){
        if(!i.open()&&!i.showPreparationPortal())return;
        for(int role=0;role<(i.open()?3:1);role++){
            var level=role==0?server.overworld():server.getLevel(VOID);var pos=role==0?i.origin:role==1?i.entry:i.end;
            hold(level,new ChunkPos(pos));
            if(!level.areEntitiesLoaded(new ChunkPos(pos).toLong()))continue;
            var uuid=UUID.nameUUIDFromBytes((i.id+"/portal/"+role).getBytes(StandardCharsets.UTF_8));
            if(level.getEntity(uuid)==null){
                var p=new PortalEntity(PortalEntity.TYPE.get(),level);p.setUUID(uuid);p.setup(i,role);p.setPos(pos.getX()+.5,pos.getY(),pos.getZ()+.5);level.addFreshEntity(p);
            }
            else if(level.getEntity(uuid) instanceof PortalEntity p)p.setup(i,role);
            if(!i.portals.contains(uuid)){i.portals.add(uuid);data.setDirty();}
        }
    }
    public boolean use(ServerPlayer player,PortalEntity portal){
        if(!player.isAlive()||player.isPassenger()||unarmed.contains(player.getUUID())||System.currentTimeMillis()<cooldown.getOrDefault(player.getUUID(),0L))return false;
        var i=data.instances.get(portal.instance);if(i==null||!i.open())return false;
        if(portal.role()==0){
            if(!player.level().dimension().equals(Level.OVERWORLD))return false;
            var destination=near(server.getLevel(VOID),i.entry,6,false);if(destination==null)return false;
            data.assignments.put(player.getUUID(),i.id);i.visitors.add(player.getUUID());persist();
            return move(player,server.getLevel(VOID),destination);
        }
        if(!i.id.equals(data.assignments.get(player.getUUID())))return false;
        return returnPlayer(player,i);
    }
    public boolean returnPlayer(ServerPlayer player,ExpeditionData.Instance i){
        var destination=near(server.overworld(),i.origin,24,true);
        boolean moved=move(player,server.overworld(),destination);
        if(moved){LogUtils.getLogger().info("Expedition {} player returned to recorded origin",i.id);}
        return moved;
    }
    public boolean move(Entity entity,ServerLevel destination,BlockPos pos){
        if(pos==null)return false;
        var departure=(ServerLevel)entity.level();var departurePos=entity.position();
        AUTHORIZED.set(true);
        try{
            boolean success;
            if(entity instanceof ServerPlayer p){p.teleportTo(destination,pos.getX()+.5,pos.getY(),pos.getZ()+.5,p.getYRot(),p.getXRot());success=p.level()==destination&&p.position().distanceToSqr(Vec3.atBottomCenterOf(pos))<4;}
            else success=entity.changeDimension(new DimensionTransition(destination,Vec3.atBottomCenterOf(pos),Vec3.ZERO,entity.getYRot(),entity.getXRot(),DimensionTransition.DO_NOTHING))!=null;
            if(success){entity.fallDistance=0;if(entity instanceof ServerPlayer p){cooldown.put(p.getUUID(),System.currentTimeMillis()+5000);unarmed.add(p.getUUID());p.setDeltaMovement(Vec3.ZERO);
                departure.playSound(null,departurePos.x,departurePos.y,departurePos.z,net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,net.minecraft.sounds.SoundSource.NEUTRAL,1,1);
                destination.playSound(null,pos,net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,net.minecraft.sounds.SoundSource.NEUTRAL,1,1);
            }}
            return success;
        }finally{AUTHORIZED.remove();}
    }
    public static BlockPos near(ServerLevel level,BlockPos origin,int radius,boolean contingency){
        // Prefer a position beside, outside the portal's trigger plane.
        for(int r=2;r<=radius;r++)for(int dy=-3;dy<=3;dy++)for(int dx=-r;dx<=r;dx++)for(int dz:new int[]{-r,r}){
            var p=origin.offset(dx,dy,dz);if(level.getWorldBorder().isWithinBounds(p)&&SafeRoute.safe(level,p))return p;
        }
        if(!contingency)return null;
        var p=origin.offset(0,4,4);for(int x=-1;x<=1;x++)for(int z=-1;z<=1;z++){
            var floor=p.offset(x,-1,z);if(level.isEmptyBlock(floor))level.setBlockAndUpdate(floor,Blocks.COBBLESTONE.defaultBlockState());
        }
        if(!SafeRoute.safe(level,p))throw new IllegalStateException("Retorno bloqueado: liberar area proxima da origem "+origin.toShortString());
        return p;
    }
    public void close(ExpeditionData.Instance i,String reason){
        if(i.state==ExpeditionData.State.CLOSED||i.state==ExpeditionData.State.FAILED)return;
        i.state=ExpeditionData.State.CLOSING;i.cursor=0;i.scanCursor=0;plans.remove(i.id);starts.remove(i.id);scans.remove(i.id);persist();
        for(var level:server.getAllLevels())for(var id:i.portals){var e=level.getEntity(id);if(e!=null)e.discard();}
        for(int role=0;role<3;role++){var level=role==0?server.overworld():server.getLevel(VOID);var pos=new ChunkPos(role==0?i.origin:role==1?i.entry:i.end);if(level!=null)level.getChunkSource().removeRegionTicket(WORK,pos,2,pos);}
        LogUtils.getLogger().info("Expedition {} closing: {}",i.id,reason);
    }
    private void persist(){data.setDirty();server.overworld().getDataStorage().save();}
    private void evacuate(ExpeditionData.Instance i){
        var level=server.getLevel(VOID);for(var p:new ArrayList<>(level.players()))if(i.contains(p.blockPosition())||i.id.equals(data.assignments.get(p.getUUID())))if(!returnPlayer(p,i))throw new IllegalStateException("Retirada nao confirmada no destino original; limpeza suspensa");
        if(level.players().stream().anyMatch(p->i.contains(p.blockPosition())))return;
        if(i.cleanupBlocked)return; // Never discard a body or start cleanup after an unconfirmed evacuation.
        if(i.bounds==null)finish(i);else {i.state=ExpeditionData.State.CLEANING;data.setDirty();}
    }
    private void finish(ExpeditionData.Instance i){
            i.state=i.error.isEmpty()?ExpeditionData.State.CLOSED:ExpeditionData.State.FAILED;i.plan=new net.minecraft.nbt.CompoundTag();if(!i.error.isEmpty())data.nextSpawn=Math.min(data.nextSpawn,System.currentTimeMillis()+60000);data.setDirty();LogUtils.getLogger().info("Expedition {} cleaned; offline return records retained",i.id);
            if(i.retryRequested){
                String structure=i.retryStructure.isBlank()?i.structure:i.retryStructure;i.retryStructure="";i.retryRequested=false;discardOutside(i);data.setDirty();
                try{var next=create(structure,i.difficulty,i.origin);next.manualPortal=true;next.requester=i.requester;data.setDirty();ensurePortals(next);}
                catch(Exception failure){server.getPlayerList().broadcastSystemMessage(Component.literal("Nao foi possivel repetir a preparacao: "+failure.getMessage()),false);}
            }
    }
    private void clean(ServerLevel level,ExpeditionData.Instance i){
        if(level.players().stream().anyMatch(p->i.contains(p.blockPosition()))){i.state=ExpeditionData.State.CLOSING;return;}
        var chunks=NativeAdapter.chunks(i);if(i.cursor>=chunks.size()){finish(i);return;}
        var pos=chunks.get(i.cursor);hold(level,pos);if(!level.areEntitiesLoaded(pos.toLong()))return;
        for(var e:new ArrayList<Entity>(){{level.getAllEntities().forEach(this::add);}})if(e.chunkPosition().equals(pos) && !(e instanceof ServerPlayer)){
            var key=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
            if(e instanceof ItemEntity item&&preparationDebris(i,item)){item.discard();continue;}
            if(e instanceof ItemEntity || remains(e)){
                if(!move(e,server.overworld(),near(server.overworld(),i.origin,24,true)))throw new IllegalStateException("Corpo/item nao transferido; limpeza suspensa");
            }else if(e instanceof OwnableEntity owner && owner.getOwnerUUID()!=null){
                if(!move(e,server.overworld(),near(server.overworld(),i.origin,24,true)))throw new IllegalStateException("Companheiro nao transferido");
            }else e.discard();
        }
        var chunk=level.getChunk(pos.x,pos.z);int budget=ExpeditionConfig.BLOCKS_PER_TICK.get();
        // Region cells are never reused. Clear only this instance's chunks, including player changes.
        for(int n=0;n<budget&&i.scanCursor<256*384;n++,i.scanCursor++){
            if((i.scanCursor&4095)==0&&chunk.getSections()[i.scanCursor>>12].hasOnlyAir()){i.scanCursor+=4095;continue;}
            int k=i.scanCursor,x=k&15,z=(k>>4)&15,y=(k>>8)-64;var at=new BlockPos(pos.getMinBlockX()+x,y,pos.getMinBlockZ()+z);
            if(!chunk.getBlockState(at).isAir()){chunk.removeBlockEntity(at);chunk.setBlockState(at,Blocks.AIR.defaultBlockState(),false);}
        }
        chunk.setUnsaved(true);if(i.scanCursor>=256*384){chunk.setAllStarts(Map.of());chunk.setAllReferences(Map.of());i.cursor++;i.scanCursor=0;level.getChunkSource().removeRegionTicket(WORK,pos,2,pos);}data.setDirty();
    }
    public static boolean remains(Entity entity){
        var key=net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        return key.getNamespace().equals("corpse")||key.getPath().contains("grave")||key.getPath().contains("tomb")||(key.getNamespace().equals("quark")&&key.getPath().contains("totem"));
    }
    /** Unopened, unvisited regions cannot have normal player loot. Preserve explicit ownership
     * including offline throwers, and keep the recovery path unchanged after first opening. */
    public static boolean preparationDebris(ExpeditionData.Instance i,ItemEntity item){
        if(i.opened!=0||!i.visitors.isEmpty()||item.getOwner()!=null||item.getTarget()!=null)return false;
        var saved=item.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        return !saved.hasUUID("Thrower")&&!saved.hasUUID("Owner");
    }
    private void guardPlayers(){
        var level=server.getLevel(VOID);
        for(var p:server.getPlayerList().getPlayers()){
            if(unarmed.contains(p.getUUID()) && p.level().getEntitiesOfClass(PortalEntity.class,p.getBoundingBox().inflate(3)).stream().noneMatch(PortalEntity::ready))unarmed.remove(p.getUUID());
            if(p.level()!=level)continue;
            var i=data.instances.get(data.assignments.get(p.getUUID()));
            if(i==null){p.connection.disconnect(Component.literal("Entrada em expedicao sem retorno registrado. Contate um administrador."));continue;}
            if(!i.open()){returnPlayer(p,i);continue;}
            if(!i.contains(p.blockPosition()))move(p,level,near(level,i.entry,6,false));
            long s=Math.max(0,(i.expires-System.currentTimeMillis())/1000);p.displayClientMessage(Component.literal("Expedicao · "+s/60+":"+String.format("%02d",s%60)+" · dificuldade "+i.difficulty),true);
        }
    }
    public void login(ServerPlayer player){
        cooldown.put(player.getUUID(),System.currentTimeMillis()+5000);unarmed.add(player.getUUID());
        var i=data.instances.get(data.assignments.get(player.getUUID()));
        if(player.level().dimension().equals(VOID) && i!=null && !i.open())returnPlayer(player,i);
    }
    private void schedule(){
        if(!ExpeditionConfig.AUTOMATIC.get()||server.getPlayerList().getPlayers().isEmpty()){releaseOrigin();return;}
        if(data.instances.values().stream().filter(ExpeditionData.Instance::active).count()>=ExpeditionConfig.MAX_ACTIVE.get()){releaseOrigin();return;}
        if(originLoading!=null){
            if(!originLoading.isDone()){
                if(System.currentTimeMillis()-originStarted>120000){LogUtils.getLogger().warn("Expedition origin preparation timed out; tickets released");releaseOrigin();return;}
                for(var pos:originTickets)server.overworld().getChunkSource().addRegionTicket(WORK,pos,2,pos);return;
            }
            var player=server.getPlayerList().getPlayer(originPlayer);BlockPos position=null;
            try{
                originLoading.join();boolean loaded=originTickets.stream().allMatch(p->server.overworld().getChunkSource().getChunkNow(p.x,p.z)!=null);
                if(loaded&&player!=null&&player.level()==server.overworld()&&!player.isSpectator())position=validOrigin(originX,originZ);
            }catch(Exception error){LogUtils.getLogger().warn("Expedition origin preparation failed",error);}
            releaseOrigin();
            if(position!=null){var ids=availableStructures();if(!ids.isEmpty()){var diffs=ExpeditionConfig.DIFFICULTIES.get();create(ids.get(server.overworld().random.nextInt(ids.size())),diffs.get(server.overworld().random.nextInt(diffs.size())),position);}return;}
            if(player!=null&&player.level()==server.overworld()&&originAttempts<24)prepareOrigin(player);
            return;
        }
        long now=System.currentTimeMillis();if(data.nextSpawn==0){nextSchedule(now);return;}
        if(now<data.nextSpawn)return;
        nextSchedule(now);
        var list=server.getPlayerList().getPlayers().stream().filter(p->p.level()==server.overworld()&&!p.isSpectator()).toList();if(list.isEmpty())return;
        if(availableStructures().isEmpty())return;originAttempts=0;prepareOrigin(list.get(server.overworld().random.nextInt(list.size())));
    }
    private List<String> availableStructures(){return ExpeditionConfig.STRUCTURES.get().stream().filter(NativeAdapter::supported).filter(id->server.registryAccess().registryOrThrow(Registries.STRUCTURE).containsKey(ResourceLocation.parse(id))).map(String::valueOf).toList();}
    private void prepareOrigin(ServerPlayer player){
        originStarted=System.currentTimeMillis();
        var level=server.overworld();double angle=level.random.nextDouble()*Math.PI*2;int min=ExpeditionConfig.MIN_DISTANCE.get(),max=Math.max(min,ExpeditionConfig.MAX_DISTANCE.get());int radius=min+level.random.nextInt(max-min+1);
        originX=player.getBlockX()+(int)(Math.cos(angle)*radius);originZ=player.getBlockZ()+(int)(Math.sin(angle)*radius);originPlayer=player.getUUID();originAttempts++;
        if(!level.getWorldBorder().isWithinBounds(new BlockPos(originX,64,originZ))){originLoading=CompletableFuture.completedFuture(null);return;}
        var futures=new ArrayList<CompletableFuture<?>>();for(int x=(originX-12)>>4;x<=(originX+12)>>4;x++)for(int z=(originZ-12)>>4;z<=(originZ+12)>>4;z++){
            var pos=new ChunkPos(x,z);originTickets.add(pos);level.getChunkSource().addRegionTicket(WORK,pos,2,pos);
            futures.add(level.getChunkSource().getChunkFuture(x,z,net.minecraft.world.level.chunk.status.ChunkStatus.FULL,true));
        }
        originLoading=CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new));
    }
    private void releaseOrigin(){for(var pos:originTickets)server.overworld().getChunkSource().removeRegionTicket(WORK,pos,2,pos);originTickets.clear();originLoading=null;}
    private void nextSchedule(long now){int min=ExpeditionConfig.INTERVAL_MIN.get(),max=Math.max(min,ExpeditionConfig.INTERVAL_MAX.get());data.nextSpawn=now+(min+server.overworld().random.nextInt(max-min+1))*60000L;data.setDirty();}
    private BlockPos validOrigin(int x,int z){
            var level=server.overworld();var p=new BlockPos(x,level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z),z);
            if(!level.getWorldBorder().isWithinBounds(p)||!SafeRoute.safe(level,p)||!SafeRoute.air(level,p.above(3))||!unclaimed(level,p))return null;
            boolean built=false;for(var at:BlockPos.betweenClosed(p.offset(-12,-4,-12),p.offset(12,4,12))){var s=level.getBlockState(at);if(level.getBlockEntity(at)!=null||s.is(net.minecraft.tags.BlockTags.PLANKS)||s.is(Blocks.COBBLESTONE)||s.is(Blocks.BRICKS)){built=true;break;}}
            if(!built)return p;
        return null;
    }
    private boolean unclaimed(ServerLevel level,BlockPos pos){
        if(ModList.get().isLoaded("arcane_ward"))try{
            var c=Class.forName("dev.minezinho.ward.WardSavedData");var saved=c.getMethod("get",ServerLevel.class).invoke(null,level);var wards=(Collection<?>)c.getMethod("all").invoke(saved);
            for(var ward:wards){var center=(Vec3)ward.getClass().getMethod("center").invoke(ward);var shape=ward.getClass().getMethod("shape").invoke(ward);var box=(AABB)shape.getClass().getMethod("bounds",Vec3.class).invoke(shape,center);if(box.inflate(16).contains(Vec3.atCenterOf(pos)))return false;}
        }catch(Exception e){LogUtils.getLogger().warn("Ward claim lookup failed",e);if(ExpeditionConfig.CLAIMS_FAIL_CLOSED.get())return false;}
        for(String id:List.of("ftbchunks","openpartiesandclaims","flan"))if(ModList.get().isLoaded(id) && ExpeditionConfig.CLAIMS_FAIL_CLOSED.get())return false;
        return true;
    }
}
