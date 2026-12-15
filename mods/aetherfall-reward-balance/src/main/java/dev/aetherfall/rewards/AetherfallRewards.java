package dev.aetherfall.rewards;

import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.bus.api.EventPriority;
import org.slf4j.Logger;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Random;

@Mod(AetherfallRewards.ID)
public final class AetherfallRewards {
    public static final String ID="aetherfall_rewards";
    public static final Logger LOG=LogUtils.getLogger();
    private static final Map<MinecraftServer,RewardEngine> ENGINES=new IdentityHashMap<>();
    public AetherfallRewards() {
        NeoForge.EVENT_BUS.addListener(this::start);
        NeoForge.EVENT_BUS.addListener(this::stop);
        NeoForge.EVENT_BUS.addListener(RewardCommands::register);
        NeoForge.EVENT_BUS.addListener(RuntimeValidation::started);
        NeoForge.EVENT_BUS.addListener(DeferredRewards::beforePiston);
        NeoForge.EVENT_BUS.addListener(DeferredRewards::afterPiston);
    }
    private void start(ServerAboutToStartEvent event) {
        try {
            var policy=RewardPolicy.load(FMLPaths.CONFIGDIR.get().resolve("aetherfall-rewards.json"));
            var journal=new BudgetJournal(event.getServer().getWorldPath(LevelResource.ROOT).resolve("data/aetherfall-rewards.journal"));
            ENGINES.put(event.getServer(),new RewardEngine(policy,journal,new Random()));
        } catch(Exception ex) { throw new IllegalStateException("Aetherfall rewards refused unsafe configuration or journal",ex); }
    }
    private void stop(ServerStoppedEvent event) {
        DeferredRewards.clear(event.getServer());
        ExternalExpeditions.clear(event.getServer());
        FillAccounting.clear();
        var engine=ENGINES.remove(event.getServer());if(engine!=null)try{engine.ledger().close();}catch(Exception ex){LOG.error("Closing reward journal",ex);}
    }
    public static RewardEngine engine(MinecraftServer server){return ENGINES.get(server);}
    static void withTestEngine(MinecraftServer server,RewardEngine test,Runnable action) {
        if(!Boolean.getBoolean("aetherfall.rewards.testMode"))throw new IllegalStateException("Test mode required");
        var old=ENGINES.put(server,test);try{action.run();}finally{ENGINES.put(server,old);}
    }
}
