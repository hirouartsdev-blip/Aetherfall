package dev.minezinho.ward;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import net.minecraft.world.InteractionResult;
import dev.minezinho.ward.spell.WardSpells;
import io.redspace.ironsspellbooks.registries.ItemRegistry;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class WardService {
    private static final Map<UUID,Long> ACTION_TIMES=new HashMap<>();
    private static final Map<UUID,Long> PREVIEW_TIMES=new HashMap<>();
    private static final Map<UUID,Integer> LAST_SYNC_TICKS=new HashMap<>();
    private static final Map<UUID,Vec3> LAST_SYNC_POSITIONS=new HashMap<>();
    public static WardSavedData get(ServerLevel level) { return WardSavedData.get(level); }
    public static boolean canPlace(ServerLevel level,BlockPos pos,ServerPlayer player) {
        var data=get(level);
        if(data.all().size()>=1024 || data.all().stream().filter(w->w.owner().equals(player.getUUID())).count()>=WardConfig.MAX_PER_OWNER.get())return false;
        double radius=Math.min(WardConfig.DEFAULT_RADIUS.get(),WardConfig.MAX_RADIUS.get());
        return !overlaps(data,WardBlocks.crystalPosition(pos),WardShape.spherical(radius),null);
    }
    private static boolean overlaps(WardSavedData data,Vec3 center,WardShape shape,WardRecord exclude) {
        for(var other:data.within(shape.bounds(center)))
            if(other!=exclude && shape.overlaps(center,other.shape(),other.center()))return true;
        return false;
    }
    public static void create(ServerLevel level,BlockPos pos,ServerPlayer player) { get(level).put(new WardRecord(pos,player.getUUID(),player.getGameProfile().getName())); }
    public static void remove(ServerLevel level,BlockPos pos) {
        var data=get(level);data.remove(pos);
        for(var player:level.players())WardNetwork.sync(player,data);
    }
    public static double capacityRemaining(ServerLevel level,BlockPos pos) {
        var r=get(level).at(pos); return r==null ? 0 : Math.max(0,r.capacity()-r.mana());
    }
    public static double addMana(ServerLevel level,BlockPos pos,double offered) {
        var d=get(level); var r=d.at(pos); if(r==null)return 0;
        boolean wasActive=r.active();double accepted=r.addMana(offered);
        if(accepted>0) {
            d.setDirty(); updateCrystal(level,r);
            if(wasActive!=r.active())for(var watcher:level.players())WardNetwork.sync(watcher,d);
        }
        return accepted;
    }
    private static void updateCrystal(ServerLevel level,WardRecord r) {
        if(!level.hasChunkAt(r.pos()))return;
        WardTotemBlock.removeLegacyCap(level,r.pos());
        if(level.getBlockEntity(r.pos()) instanceof WardTotemBlockEntity be)be.setPowered(r.mana()>0);
    }
    public static void handleAction(ServerPlayer player,BlockPos pos,int action,String value) {
        long now=System.currentTimeMillis(),previous=ACTION_TIMES.getOrDefault(player.getUUID(),0L);
        if(now-previous<150)return;
        ACTION_TIMES.put(player.getUUID(),now);
        var level=player.serverLevel(); var data=get(level); var r=data.at(pos);
        if(r==null || player.distanceToSqr(r.center())>64 || !level.hasChunkAt(r.pos()) || !level.getBlockState(r.pos()).is(WardBlocks.TOTEM.get()))return;
        if(value==null || value.length()>64)return;
        if(action==0) { WardNetwork.update(player,r); return; }
        if(action==1) { message(player,"Selecione Transferência de Mana e segure a tecla de usar magia do Iron's."); return; }
        if(action==8) {
            if(now-PREVIEW_TIMES.getOrDefault(player.getUUID(),0L)<30000) { message(player,"A prévia já está visível por 30 segundos.");return; }
            PREVIEW_TIMES.put(player.getUUID(),now);WardNetwork.preview(player,r);return;
        }
        if(!r.canManage(player.getUUID()))return;
        try {
            if(action==2) {
                int radius=Integer.parseInt(value);
                if(radius<8 || radius>WardConfig.MAX_RADIUS.get()) { message(player,"Raio permitido: 8–"+WardConfig.MAX_RADIUS.get()+" blocos."); return; }
                if(overlaps(data,r.center(),WardShape.spherical(radius),r)) { message(player,"A nova área sobrepõe outro totem.");return; }
                r.radius(radius); data.rebuild();data.setDirty();
                for(var watcher:level.players()) WardNetwork.sync(watcher,data);
            } else if(action==9) {
                String[] values=value.split(",",-1);
                if(values.length!=6)throw new IllegalArgumentException("six extents required");
                int[] sizes=new int[6];
                for(int i=0;i<6;i++) {
                    sizes[i]=Integer.parseInt(values[i].trim());
                    if(sizes[i]<1 || sizes[i]>WardConfig.MAX_RADIUS.get()) {
                        message(player,"Cada direção aceita de 1 a "+WardConfig.MAX_RADIUS.get()+" blocos.");return;
                    }
                }
                WardShape shape=new WardShape(sizes[0],sizes[1],sizes[2],sizes[3],sizes[4],sizes[5]);
                if(overlaps(data,r.center(),shape,r)) { message(player,"A nova área sobrepõe outro totem.");return; }
                r.shape(shape);data.rebuild();data.setDirty();
                for(var watcher:level.players())WardNetwork.sync(watcher,data);
            } else if(action==3 || action==6) {
                invite(player,r,value,action==6); return;
            } else if(action==4) {
                UUID id=UUID.fromString(value);
                if(r.owner().equals(id)) { message(player,"O dono original não pode ser removido.");return; }
                r.revoke(id);data.setDirty();
            } else if(action==5) {
                if(!value.equals("true") && !value.equals("false")) { message(player,"Estado inválido.");return; }
                r.setEnabled(Boolean.parseBoolean(value));data.setDirty();updateCrystal(level,r);
                for(var watcher:level.players())WardNetwork.sync(watcher,data);
            } else if(action==7) {
                UUID id=UUID.fromString(value);
                if(r.owner().equals(id)) { message(player,"O dono original mantém a administração.");return; }
                r.demoteManager(id);data.setDirty();
            }
        } catch(IllegalArgumentException ignored) { message(player,"Valor inválido."); }
        WardNetwork.update(player,r);
    }
    private static void invite(ServerPlayer player,WardRecord record,String name,boolean administrator) {
        if(!name.matches("[A-Za-z0-9_]{1,16}")) { message(player,"Digite o nome de um jogador.");return; }
        var server=player.serverLevel().getServer();
        var online=server.getPlayerList().getPlayerByName(name);
        if(online!=null) { grant(player,record,online.getGameProfile(),administrator);WardNetwork.update(player,record);return; }
        var level=player.serverLevel();var requester=player.getUUID();var base=record.pos();
        // Resolve offline names away from the simulation thread and recheck authority on completion.
        CompletableFuture.supplyAsync(()->server.getProfileCache().get(name)).whenComplete((profile,error)->server.execute(()->{
            var current=server.getPlayerList().getPlayer(requester);var latest=get(level).at(base);
            if(current==null || current.serverLevel()!=level || latest==null || !latest.canManage(requester)
                || current.distanceToSqr(latest.center())>64 || !level.hasChunkAt(base)
                || !level.getBlockState(base).is(WardBlocks.TOTEM.get())) return;
            if(error!=null || profile==null || profile.isEmpty()) { message(current,"Jogador não encontrado. Tente quando ele estiver online.");return; }
            grant(current,latest,profile.get(),administrator);WardNetwork.update(current,latest);
        }));
        message(player,"Buscando jogador…");
    }
    private static void grant(ServerPlayer requester,WardRecord record,GameProfile profile,boolean administrator) {
        if(record.accessCount()>=128 && !record.allows(profile.getId())) { message(requester,"Limite de 128 membros.");return; }
        if(administrator)record.grantManager(profile.getId(),profile.getName());else record.allow(profile.getId(),profile.getName());
        get(requester.serverLevel()).setDirty();
    }
    private static void message(ServerPlayer player,String value) { player.displayClientMessage(Component.literal(value),true); }
    public static void register() {
        NeoForge.EVENT_BUS.addListener(WardService::tick);
        NeoForge.EVENT_BUS.addListener(WardService::commands);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,WardService::shiftInspect);
        NeoForge.EVENT_BUS.addListener(WardService::stopped);
    }
    private static void shiftInspect(PlayerInteractEvent.RightClickBlock event) {
        if(!(event.getEntity() instanceof ServerPlayer player) || !player.isShiftKeyDown()
            || !event.getLevel().getBlockState(event.getPos()).is(WardBlocks.TOTEM.get())) return;
        var record=get(player.serverLevel()).at(WardBlocks.resolveBase(player.level(),event.getPos()));
        if(record==null || player.distanceToSqr(record.center())>64)return;
        WardNetwork.open(player,record);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }
    private static void tick(ServerTickEvent.Post event) {
        var server=event.getServer(); int tick=server.getTickCount();
        if(tick%10!=0)return;
        for(var level:server.getAllLevels()) {
            var data=get(level); boolean dirty=false;
            if(tick%20==0) {
                for(var r:data.all()) {
                    if(r.active())dirty=true;
                    r.settle(System.currentTimeMillis()); updateCrystal(level,r);
                }
                if(dirty || tick%1200==0)data.setDirty();
            }
            for(var player:level.players()) {
                UUID id=player.getUUID();int elapsed=tick-LAST_SYNC_TICKS.getOrDefault(id,tick-40);
                Vec3 previous=LAST_SYNC_POSITIONS.get(id);
                boolean fast=player.getAbilities().flying || player.isFallFlying() || player.isPassenger()
                    || player.getDeltaMovement().lengthSqr()>.16 || (previous!=null && previous.distanceToSqr(player.position())>=64);
                if(elapsed>=40 || (fast && elapsed>=10)) {
                    WardNetwork.sync(player,data);LAST_SYNC_TICKS.put(id,tick);LAST_SYNC_POSITIONS.put(id,player.position());
                }
            }
        }
        if(tick%1200==0) {
            ACTION_TIMES.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
            PREVIEW_TIMES.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
            LAST_SYNC_TICKS.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
            LAST_SYNC_POSITIONS.keySet().removeIf(id->server.getPlayerList().getPlayer(id)==null);
        }
    }
    private static void stopped(ServerStoppedEvent event) {
        ACTION_TIMES.clear();PREVIEW_TIMES.clear();LAST_SYNC_TICKS.clear();LAST_SYNC_POSITIONS.clear();
    }
    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("arcaneWard")
            .then(Commands.literal("give").requires(s->s.hasPermission(2)).executes(c->{
                var p=c.getSource().getPlayerOrException();p.getInventory().placeItemBackInInventory(new ItemStack(WardBlocks.TOTEM_ITEM.get()));return 1;
            }))
            .then(Commands.literal("spell").requires(s->s.hasPermission(2)).executes(c->{
                var book=new ItemStack(ItemRegistry.COPPER_SPELL_BOOK.get());
                var container=ISpellContainer.create(1,true,true).mutableCopy();
                if(!container.addSpellAtIndex(WardSpells.MANA_TRANSFER.get(),1,0,true))throw new IllegalStateException("Unable to create mana sharing book");
                ISpellContainer.set(book,container.toImmutable());
                c.getSource().getPlayerOrException().getInventory().placeItemBackInInventory(book);return 1;
            }))
            .then(Commands.literal("list").requires(s->s.hasPermission(2)).executes(c->{
                var d=get(c.getSource().getLevel());
                c.getSource().sendSuccess(()->Component.literal("Totens nesta dimensão: "+d.all().size()),false);return d.all().size();
            })));
    }
    private WardService() {}
}

