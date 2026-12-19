package dev.aetherfall.mana;

import dev.aetherfall.mana.core.*;
import dev.aetherfall.mana.mixin.MagicDataAccess;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import java.io.*;
import java.util.*;
import java.util.function.LongSupplier;

/** All accounting mutations run on the authoritative server thread. */
public final class ManaEconomy {
    public static final boolean BASELINE=Boolean.getBoolean("aetherfall.mana.baseline");
    private static final Map<UUID,Live> LIVE=new HashMap<>();
    private static final Map<UUID,PendingLogin> JOINING=new HashMap<>();
    private static ManaJournal journal;
    private static LongSupplier clock=System::currentTimeMillis;
    private static final class PendingLogin {
        final ServerPlayer player;final float nativeMana;final long started;
        boolean entityTick,playerTick;double recovery;
        PendingLogin(ServerPlayer player){this.player=player;nativeMana=raw(MagicData.getPlayerMagicData(player));started=clock.getAsLong();}
    }
    private static final class Live {
        final ServerPlayer player;final MagicData magic;final ManaAccount account;
        float published;double multiplier;long checkpoint,synced;boolean busy,failed;int externalDepth;int lastSettlementTick=Integer.MIN_VALUE;
        Live(ServerPlayer p,ManaAccount a){player=p;magic=MagicData.getPlayerMagicData(p);account=a;published=raw(magic);multiplier=onlineMultiplier(p);checkpoint=a.referenceMillis;}
    }
    public static void register(){
        if(BASELINE)return;
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->{LIVE.clear();JOINING.clear();journal=new ManaJournal(e.getServer().getWorldPath(LevelResource.ROOT).resolve("data/aetherfall-mana"));});
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,(PlayerEvent.PlayerLoggedInEvent e)->{if(e.getEntity() instanceof ServerPlayer p)stageLogin(p);});
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(PlayerEvent.PlayerLoggedOutEvent e)->{if(e.getEntity() instanceof ServerPlayer p)close(p);});
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(PlayerEvent.PlayerRespawnEvent e)->{if(e.getEntity() instanceof ServerPlayer p)respawn(p);});
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(PlayerEvent.PlayerChangedDimensionEvent e)->{if(e.getEntity() instanceof ServerPlayer p){settle(p);sync(LIVE.get(p.getUUID()),true);}});
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(PlayerTickEvent.Post e)->{if(e.getEntity() instanceof ServerPlayer p){var joining=joining(p);if(joining!=null){joining.playerTick=true;open(p);}settle(p);}});
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(EntityTickEvent.Post e)->{if(e.getEntity() instanceof ServerPlayer p){var joining=joining(p);if(joining!=null){joining.entityTick=true;open(p);}}});
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,(LivingDeathEvent e)->{if(e.getEntity() instanceof ServerPlayer p){settle(p);var l=live(p);if(l!=null){l.account.deathPending=true;checkpoint(l);}}});
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,ManaEconomy::sleepFinished);
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e)->{for(var pending:List.copyOf(JOINING.values()))close(pending.player);for(var l:List.copyOf(LIVE.values()))close(l.player);});
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{LIVE.clear();JOINING.clear();journal=null;clock=System::currentTimeMillis;});
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST,(io.redspace.ironsspellbooks.api.events.SpellPreCastEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p&&loginPending(p)){e.setCanceled(true);p.displayClientMessage(Component.literal("Aguarde a restauração dos seus equipamentos e da mana."),true);}
        });
        NeoForge.EVENT_BUS.addListener((io.redspace.ironsspellbooks.api.events.SpellPreCastEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p&&e.getSpellId().toString().equals("irons_spellbooks:gluttony")){
                e.setCanceled(true);p.displayClientMessage(Component.literal("Glutonaria está suspensa na economia de mana: comer não recupera mana extra."),true);
            }
        });
    }
    /** Invoked before Arcanum's login clamp as well as by the ordinary login listener. */
    public static void stageLogin(ServerPlayer player){
        if(BASELINE||journal==null||live(player)!=null||joining(player)!=null)return;
        JOINING.put(player.getUUID(),new PendingLogin(player));
    }
    public static boolean loginPending(ServerPlayer player){return joining(player)!=null;}
    private static PendingLogin joining(ServerPlayer player){var pending=JOINING.get(player.getUUID());return pending!=null&&pending.player==player?pending:null;}
    public static void open(ServerPlayer player){
        if(BASELINE||journal==null)return;
        var existing=live(player);if(existing!=null)return;
        var pending=joining(player);
        if(pending!=null&&(!pending.entityTick||!pending.playerTick))return;
        long now=clock.getAsLong();var magic=MagicData.getPlayerMagicData(player);
        try{
            var previous=LIVE.remove(player.getUUID());
            if(previous!=null&&previous.failed)throw new IOException("Mana account is locked after a failed save");
            ManaAccount account=previous==null?journal.load(player.getUUID()):previous.account;
            if(account==null)account=new ManaAccount(pending==null?raw(magic):pending.nativeMana,maximum(player),now);
            else account.advance(now,maximum(player),1,ManaConfig.FULL_SECONDS.get());
            if(pending!=null)account.pendingRecovery+=pending.recovery;
            double recovery=account.pendingRecovery;account.pendingRecovery=0;account.grant(recovery);
            if(pending!=null)JOINING.remove(player.getUUID(),pending);
            var l=new Live(player,account);LIVE.put(player.getUUID(),l);
            publish(l);checkpoint(l);sync(l,true);
        }catch(IOException error){
            player.connection.disconnect(Component.literal("Não foi possível ler o registro de mana. Restaure o backup antes de entrar."));
            throw new UncheckedIOException(error);
        }
    }
    public static void close(ServerPlayer player){
        var pending=joining(player);
        if(pending!=null){
            try{
                var account=journal.load(player.getUUID());
                if(account==null)account=new ManaAccount(pending.nativeMana,Math.max(maximum(player),Math.max(0,pending.nativeMana)),pending.started);
                account.pendingRecovery+=pending.recovery;
                journal.save(player.getUUID(),account);
                JOINING.remove(player.getUUID(),pending);
            }catch(IOException failed){
                try{journal.block(player.getUUID(),"Pending login recovery save failed: "+failed);}catch(IOException lockFailure){failed.addSuppressed(lockFailure);player.getServer().halt(false);}
                throw new UncheckedIOException(failed);
            }
        }
        var l=live(player);if(l==null)return;settle(player);checkpoint(l);LIVE.remove(player.getUUID(),l);
    }
    private static void respawn(ServerPlayer player){
        if(journal==null)return;
        JOINING.remove(player.getUUID());
        var old=LIVE.remove(player.getUUID());
        try{
            if(old!=null&&old.failed)throw new IOException("Cannot respawn a locked mana account");
            var a=old==null?journal.load(player.getUUID()):old.account;
            if(a==null)a=new ManaAccount(0,maximum(player),clock.getAsLong());
            // Iron's and Arcanum respawn listeners have already applied their original rules.
            a.deathPending=false;a.authoritative(raw(MagicData.getPlayerMagicData(player)),maximum(player),clock.getAsLong());
            var l=new Live(player,a);LIVE.put(player.getUUID(),l);publish(l);checkpoint(l);sync(l,true);
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    public static void settle(ServerPlayer player){
        var l=live(player);if(l==null||l.busy||l.externalDepth>0||!player.getServer().isSameThread())return;
        // A spell may read mana many times while validating one native debit. Keep
        // that transaction stable; elapsed wall time is caught up on the next tick.
        if(l.failed)throw new IllegalStateException("Mana account locked after a failed transaction");
        int tick=player.getServer().getTickCount();
        if(l.lastSettlementTick==tick){
            double cap=maximum(player);
            if(Double.compare(cap,l.account.maximum)!=0){
                // Equipment can change within a tick. Clamp immediately, without
                // inserting regeneration into a native payment transaction.
                l.account.advance(clock.getAsLong(),cap,0,ManaConfig.FULL_SECONDS.get());publish(l);checkpoint(l);sync(l,true);
            }
            return;
        }
        l.lastSettlementTick=tick;
        l.busy=true;
        try{
            float before=raw(l.magic);boolean changed=Float.compare(before,l.published)!=0;
            if(changed)l.account.observe(l.published,before);
            double currentMax=maximum(player),currentMultiplier=onlineMultiplier(player);boolean changedMax=Double.compare(currentMax,l.account.maximum)!=0;
            l.account.advance(clock.getAsLong(),currentMax,Math.min(l.multiplier,currentMultiplier),ManaConfig.FULL_SECONDS.get());
            l.multiplier=currentMultiplier;publish(l);
            if(changed||changedMax||clock.getAsLong()-l.checkpoint>=ManaConfig.CHECKPOINT_SECONDS.get()*1000L)checkpoint(l);
            sync(l,false);
        }finally{l.busy=false;}
    }
    /** Called after external setMana or Ward's committed direct-field writes. */
    public static void adopt(ServerPlayer player){observe(player,MagicData.getPlayerMagicData(player));}
    public static void beginExternal(ServerPlayer player){settle(player);var l=live(player);if(l!=null)l.externalDepth++;}
    public static boolean externalActive(ServerPlayer player){var l=live(player);return l!=null&&l.externalDepth>0;}
    public static void endExternal(ServerPlayer player){var l=live(player);if(l!=null){l.externalDepth=Math.max(0,l.externalDepth-1);if(l.externalDepth==0)adopt(player);}}
    public static void abortExternal(ServerPlayer player,RuntimeException cause){
        var l=live(player);if(l==null)return;l.externalDepth=0;l.failed=true;
        try{journal.block(player.getUUID(),"Upstream transfer commit failed: "+cause);}
        catch(IOException error){cause.addSuppressed(error);player.getServer().halt(false);}
        if(player.connection!=null)player.connection.disconnect(Component.literal("Transferência de mana bloqueada após falha de gravação. Restaure um backup consistente."));
    }
    public static void observe(ServerPlayer player,MagicData data){
        var l=live(player);if(l==null||l.busy||l.externalDepth>0||l.magic!=data)return;
        if(l.failed)throw new IllegalStateException("Mana account locked after a failed transaction");
        l.busy=true;
        try{
            float current=raw(data);if(Float.compare(l.published,current)==0)return;
            l.account.observe(l.published,current);l.published=current;
            double cap=maximum(player);if(l.account.balance>cap)l.account.balance=cap;
            if(!Float.isFinite(current)||current<0||current>cap)publish(l);
            // Keep the dependency's exact float until its payment validator
            // returns, retaining the fractional remainder in the ledger.
            checkpoint(l);sync(l,true);
        }finally{l.busy=false;}
    }
    public static void restore(ServerPlayer player,double amount,String reason){
        var pending=joining(player);
        if(pending!=null){
            double recovery=Math.max(0,Double.isFinite(amount)?amount:0);
            if(!Double.isFinite(pending.recovery+recovery))throw new IllegalArgumentException("Pending mana recovery overflow");
            pending.recovery+=recovery;
            return;
        }
        settle(player);var l=live(player);
        if(l==null){if(!BASELINE)throw new IllegalStateException("Mana account must be open before restoring mana");return;}
        l.busy=true;
        try{l.account.grant(amount);publish(l);checkpoint(l);sync(l,true);}finally{l.busy=false;}
    }
    private static void publish(Live l){
        boolean previous=l.busy;l.busy=true;
        try{
            float proposed=ManaAccount.publishableFloat(l.account.balance);
            if(Float.compare(raw(l.magic),proposed)!=0)l.magic.setMana(proposed);
            float accepted=raw(l.magic);
            if(Float.compare(accepted,proposed)!=0)l.account.balance=ManaAccount.clamp(accepted,l.account.maximum);
            l.published=accepted;
        }finally{l.busy=previous;}
    }
    private static void checkpoint(Live l){
        try{journal.save(l.player.getUUID(),l.account);l.checkpoint=l.account.referenceMillis;}
        catch(IOException e){
            l.failed=true;
            try{journal.block(l.player.getUUID(),"Failed mana commit: "+e);}
            catch(IOException lockFailure){e.addSuppressed(lockFailure);l.player.getServer().halt(false);}
            if(l.player.connection!=null)l.player.connection.disconnect(Component.literal("Falha ao salvar a mana. Conta bloqueada até restaurar um backup consistente."));
            throw new UncheckedIOException("Could not commit mana transaction; restore a consistent world backup",e);
        }
    }
    private static void sync(Live l,boolean force){
        if(l==null||l.player.connection==null)return;
        long now=clock.getAsLong();if(!force&&now-l.synced<1000)return;
        ManaSync.send(l.player,l.account.balance,l.account.maximum);l.synced=now;
    }
    private static void sleepFinished(SleepFinishedTimeEvent event){
        if(!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)||event.getNewTime()<=level.getDayTime()||DayRestSystem.isDaytime(level))return;
        long wakeDay=Math.floorDiv(event.getNewTime(),24000);
        double skippedSeconds=((double)event.getNewTime()-level.getDayTime())*ManaConfig.SLEEP_SECONDS_PER_TICK.get();
        for(var p:level.players())if(p.isSleeping()&&p.isSleepingLongEnough()&&!DayRestSystem.isDayRest(p)){
            settle(p);var l=live(p);if(l==null)continue;
            if(l.account.sleep(wakeDay,skippedSeconds*onlineMultiplier(p),ManaConfig.FULL_SECONDS.get())){publish(l);checkpoint(l);sync(l,true);}
        }
    }
    public static double potionAmount(int amplifier,double intensity){
        int value=switch(Math.clamp(amplifier,0,3)){case 0->ManaConfig.POTION_I.get();case 1->ManaConfig.POTION_II.get();case 2->ManaConfig.POTION_III.get();default->ManaConfig.POTION_IV.get();};
        return value*Math.clamp(Double.isFinite(intensity)?intensity:0,0d,1d);
    }
    public static ManaAccount snapshot(ServerPlayer player){settle(player);var l=live(player);return l==null?null:l.account;}
    public static void testClock(LongSupplier value){if(!Boolean.getBoolean("aetherfall.mana.testMode"))throw new SecurityException("Test clock disabled");clock=Objects.requireNonNull(value);for(var l:LIVE.values())l.lastSettlementTick=Integer.MIN_VALUE;}
    private static Live live(ServerPlayer player){var l=LIVE.get(player.getUUID());return l!=null&&l.player==player?l:null;}
    private static float raw(MagicData magic){return ((MagicDataAccess)magic).aetherfallMana$raw();}
    private static double maximum(ServerPlayer player){return ManaAccount.cap(player.getAttributeValue(AttributeRegistry.MAX_MANA));}
    private static double onlineMultiplier(ServerPlayer player){return (player.getFoodData().getFoodLevel()==20?ManaConfig.HUNGER.get():1d)+(DayRestSystem.isResting(player)?ManaConfig.DAY_REST_BONUS.get():0d);}
    private ManaEconomy(){}
}

