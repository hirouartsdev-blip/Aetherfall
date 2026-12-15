package dev.aetherfall.mana.smoke;
import dev.aetherfall.mana.ManaEconomy;
import dev.aetherfall.mana.core.ManaJournal;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** Real modded ServerPlayers with an accelerated real-time clock, no production world. */
public final class ManaRuntimeChecks {
    private static final List<String> PASSES=new ArrayList<>();
    private static final AtomicLong NOW=new AtomicLong(System.currentTimeMillis());
    private static final UUID RESTART=UUID.fromString("d5e61e50-bbe2-44b9-aa20-000000000001");
    private static void clock(){ManaEconomy.testClock(NOW::get);}
    private static void advance(long ms){NOW.addAndGet(ms);clock();}
    private static void expect(double actual,double expected,String label){if(Math.abs(actual-expected)>0.0001)throw new AssertionError(label+": "+actual+" != "+expected);PASSES.add(label);}
    public static void run(MinecraftServer server)throws Exception{
        clock();
        for(double max:new double[]{50,100,400}){
            var p=ManaTestPlayers.create(server,"Regen"+(int)max,max);ManaEconomy.open(p);var d=MagicData.getPlayerMagicData(p);p.getFoodData().setFoodLevel(19);clock();ManaEconomy.settle(p);d.setMana(0);
            advance(3600000);expect(ManaEconomy.snapshot(p).balance,max/8,"Online hour max "+max);
            advance(25200000);expect(ManaEconomy.snapshot(p).balance,max,"Online eight hours max "+max);
            d.setMana(0);p.getFoodData().setFoodLevel(20);clock();ManaEconomy.settle(p);advance(19200000);expect(ManaEconomy.snapshot(p).balance,max,"Full hunger five hours twenty max "+max);
            d.setMana(0);ManaEconomy.close(p);advance(14400000);ManaEconomy.open(p);expect(ManaEconomy.snapshot(p).balance,max/2,"Offline ignores full hunger max "+max);
            ManaEconomy.open(p);expect(ManaEconomy.snapshot(p).balance,max/2,"Duplicate login no extra credit max "+max);
            ManaEconomy.close(p);ManaEconomy.open(p);expect(ManaEconomy.snapshot(p).balance,max/2,"Same-time reconnect max "+max);
            ManaEconomy.close(p);
        }
        var p=ManaTestPlayers.create(server,"EquipMana",50);ManaEconomy.open(p);var d=MagicData.getPlayerMagicData(p);p.getFoodData().setFoodLevel(19);clock();ManaEconomy.settle(p);d.setMana(0);
        var attribute=p.getAttribute(AttributeRegistry.MAX_MANA);var gear=ResourceLocation.parse("aetherfall_mana:test_gear");
        advance(3600000);attribute.addTransientModifier(new AttributeModifier(gear,350,AttributeModifier.Operation.ADD_VALUE));
        expect(ManaEconomy.snapshot(p).balance,6.25,"Raising max cannot credit past hour at new cap");
        advance(3600000);expect(ManaEconomy.snapshot(p).balance,56.25,"Future regen uses increased maximum");
        attribute.removeModifier(gear);clock();expect(ManaEconomy.snapshot(p).balance,50,"Equipment removal clamps reserve");
        attribute.addTransientModifier(new AttributeModifier(gear,350,AttributeModifier.Operation.ADD_VALUE));clock();expect(ManaEconomy.snapshot(p).balance,50,"Re-equipping cannot rescale balance");
        d.setMana(0);clock();ManaEconomy.settle(p);advance(3600000);expect(ManaEconomy.snapshot(p).balance,50,"One stalled tick catches up one real hour");
        d.setMana(0);d.addMana(3.25f);expect(ManaEconomy.snapshot(p).balance,3.25,"Explicit refund not reduced as natural regeneration");
        d.setMana(123);expect(ManaEconomy.snapshot(p).balance,123,"Administrative absolute mana gain retained");
        var stable=d.getMana();NOW.addAndGet(200);expect(d.getMana(),stable,"Native payment reads stable inside same server tick");clock();ManaEconomy.settle(p);
        d.setMana(0);var before=dev.arcanum.irons.manabirth.ManaBirthController.profileFor(p).orElseThrow();
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerRespawnEvent(p,false));
        expect(ManaEconomy.snapshot(p).balance,0,"Respawn preserves native zero mana setting");
        if(!before.equals(dev.arcanum.irons.manabirth.ManaBirthController.profileFor(p).orElseThrow()))throw new AssertionError("Birth profile changed during respawn");PASSES.add("Birth profile stable through respawn");
        // Accelerate vanilla's deep-sleep threshold, preserving its real skip event.
        // No fixed three-minute award: only nominal seconds actually skipped count.
        var sleepLevel=server.overworld();long oldDayTime=sleepLevel.getDayTime();
        var bed=new net.minecraft.core.BlockPos(12,200,12);var oldBed=sleepLevel.getBlockState(bed);
        sleepLevel.setBlockAndUpdate(bed,net.minecraft.world.level.block.Blocks.RED_BED.defaultBlockState());
        var counter=net.minecraft.world.entity.player.Player.class.getDeclaredField("sleepCounter");counter.setAccessible(true);
        long sleepDay=Math.max(Math.floorDiv(oldDayTime,24000),ManaEconomy.snapshot(p).lastSleepDay);
        long nightStart=sleepDay*24000+13000,wake=(sleepDay+1)*24000;
        try {
            p.getFoodData().setFoodLevel(19);clock();ManaEconomy.settle(p);d.setMana(0);
            sleepLevel.setDayTime(nightStart);
            p.startSleeping(bed);p.stopSleepInBed(true,true);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.SleepFinishedTimeEvent(sleepLevel,wake,nightStart));
            expect(ManaEconomy.snapshot(p).balance,0,"Canceled night sleep earns no skipped-time recovery");
            p.startSleeping(bed);counter.setInt(p,100);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.SleepFinishedTimeEvent(sleepLevel,wake,nightStart));
            double fullNight=400d*550*1.5/28800;
            expect(ManaEconomy.snapshot(p).balance,fullNight,"Valid night skip11000ticks recovers550 nominal seconds at bed rate1.5, hunger19");
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.SleepFinishedTimeEvent(sleepLevel,wake,nightStart));
            expect(ManaEconomy.snapshot(p).balance,fullNight,"Repeated same wake cannot credit skipped night twice");
            p.stopSleepInBed(true,true);
            nightStart=(sleepDay+1)*24000+20000;wake=(sleepDay+2)*24000;
            sleepLevel.setDayTime(nightStart);d.setMana(0);p.startSleeping(bed);counter.setInt(p,100);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.SleepFinishedTimeEvent(sleepLevel,wake,nightStart));
            expect(ManaEconomy.snapshot(p).balance,400d*200*1.5/28800,"Late night skip4000ticks grants only200 nominal seconds at bed rate1.5");
            p.stopSleepInBed(true,true);
            nightStart=(sleepDay+2)*24000+20000;wake=(sleepDay+3)*24000;
            sleepLevel.setDayTime(nightStart);p.getFoodData().setFoodLevel(20);clock();ManaEconomy.settle(p);d.setMana(0);
            p.startSleeping(bed);counter.setInt(p,100);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.level.SleepFinishedTimeEvent(sleepLevel,wake,nightStart));
            expect(ManaEconomy.snapshot(p).balance,400d*200*2/28800,"Full hunger plus bed uses additive rate2 for skipped night, not multiplied rate3");
        } finally {
            if(p.isSleeping())p.stopSleepInBed(true,true);
            sleepLevel.setDayTime(oldDayTime);sleepLevel.setBlockAndUpdate(bed,oldBed);p.getFoodData().setFoodLevel(19);clock();ManaEconomy.settle(p);
        }
        // Simulate the cancellation used by revive mods. LOWEST non-canceled listener must not mark a death.
        java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingDeathEvent> revive=e->{if(e.getEntity()==p)e.setCanceled(true);};
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST,revive);
        var death=new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(p,p.damageSources().generic());NeoForge.EVENT_BUS.post(death);NeoForge.EVENT_BUS.unregister(revive);
        if(!death.isCanceled()||ManaEconomy.snapshot(p).deathPending)throw new AssertionError("Canceled revive death changed mana death state");PASSES.add("Revive-canceled death leaves original mana rules intact");
        ManaEconomy.close(p);
        var restart=ManaTestPlayers.create(server,RESTART,"RestartMana",400);ManaEconomy.open(restart);restart.getFoodData().setFoodLevel(19);clock();ManaEconomy.settle(restart);MagicData.getPlayerMagicData(restart).setMana(0);ManaEconomy.close(restart);
        var a=new ManaJournal(server.getWorldPath(LevelResource.ROOT).resolve("data/aetherfall-mana")).load(RESTART);
        Files.writeString(Path.of("restart-reference.txt"),Long.toString(a.referenceMillis));
        Files.writeString(Path.of("../audit/runtime-clock-tests.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(PASSES));
        ManaEconomy.testClock(System::currentTimeMillis);
    }
    public static void restart(MinecraftServer server)throws Exception{
        long reference=Long.parseLong(Files.readString(Path.of("restart-reference.txt")).trim());NOW.set(reference+28800000);clock();
        var p=ManaTestPlayers.create(server,RESTART,"RestartMana",400);ManaEconomy.open(p);expect(ManaEconomy.snapshot(p).balance,400,"Actual dedicated server restart recovers eight offline hours");
        ManaEconomy.close(p);ManaEconomy.open(p);expect(ManaEconomy.snapshot(p).balance,400,"Restart followed by reconnect does not duplicate credit");ManaEconomy.close(p);
        Files.writeString(Path.of("../audit/runtime-restart-tests.json"),new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(PASSES));Files.delete(Path.of("restart-reference.txt"));ManaEconomy.testClock(System::currentTimeMillis);
    }
}
