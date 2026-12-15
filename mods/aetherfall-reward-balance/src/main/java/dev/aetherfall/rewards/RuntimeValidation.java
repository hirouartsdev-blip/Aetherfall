package dev.aetherfall.rewards;
import com.google.gson.*;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import java.nio.file.*;
import java.util.Map;
/** Opt-in, disposable-world harness; never runs in a normal installation. */
public final class RuntimeValidation {
    static final Path OUT=Path.of("../validation");
    static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
    static int checks;
    static void check(boolean b,String label){checks++;if(!b)throw new AssertionError(label);}
    static void write(String name,Object obj)throws Exception{Files.createDirectories(OUT);Files.writeString(OUT.resolve(name+".json"),JSON.toJson(obj));}
    static void started(ServerStartedEvent e){if(Boolean.getBoolean("aetherfall.rewards.validate"))e.getServer().execute(()->run(e.getServer()));}
    static void run(MinecraftServer server){
        if(!Boolean.getBoolean("aetherfall.rewards.testMode"))throw new IllegalStateException("Disposable test mode required");
        try{
            if(Boolean.getBoolean("aetherfall.rewards.freshRegression")){
                FreshContainerRegression.run(server);
                write("last-run",Map.of("status","PASS","checks",checks,"suite","fresh-container-regression"));
                return;
            }
            if(Files.exists(OUT.resolve("phase1-state.json"))){LootrAcceptance.restart(server);if(Boolean.getBoolean("aetherfall.rewards.full"))LootSimulation.run(server);}
            else {LootSimulation.run(server);LootrAcceptance.first(server);}
            RouteAcceptance.run(server);
            ExtraAcceptance.run(server);
            server.saveEverything(true,true,true);
            write("last-run",Map.of("status","PASS","checks",checks));
            AetherfallRewards.LOG.info("AETHERFALL_REWARDS_VALIDATION_PASS checks={}",checks);
        }catch(Throwable ex){AetherfallRewards.LOG.error("AETHERFALL_REWARDS_VALIDATION_FAILED",ex);try{write("last-run",Map.of("status","FAIL","error",ex.toString(),"checks",checks));}catch(Exception ignored){}}
        finally{server.halt(false);}
    }
}
