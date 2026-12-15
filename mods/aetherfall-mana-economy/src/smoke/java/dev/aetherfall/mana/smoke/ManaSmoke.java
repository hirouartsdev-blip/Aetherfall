package dev.aetherfall.mana.smoke;
import com.google.gson.*;
import java.nio.file.*;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
@Mod("aetherfall_mana_smoke")
public final class ManaSmoke {
    boolean done;
    public ManaSmoke(){NeoForge.EVENT_BUS.addListener(this::tick);NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e)->Runtime.getRuntime().halt(0));}
    private void tick(ServerTickEvent.Post event){
        if(done||event.getServer().getTickCount()<30)return;done=true;
        try{
            // Iron's builds its spell configuration at datapack sync, normally
            // triggered by a real login. Embedded actors must run this phase too.
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.OnDatapackSyncEvent(event.getServer().getPlayerList(),null));
            var rows=new JsonArray();
            for(var spell:io.redspace.ironsspellbooks.api.registry.SpellRegistry.REGISTRY){
                var row=new JsonObject();row.addProperty("id",spell.getSpellResource().toString());row.addProperty("class",spell.getClass().getName());row.addProperty("isEnabled",spell.isEnabled());row.addProperty("configuredMaxLevel",spell.getMaxLevel());row.addProperty("originalDefaultMaxLevel",spell.getDefaultConfig().maxLevel);row.addProperty("castType",spell.getCastType().name());
                var costs=new JsonArray();for(int l=1;l<=Math.max(spell.getMaxLevel(),spell.getDefaultConfig().maxLevel);l++){var lv=new JsonObject();lv.addProperty("level",l);lv.addProperty("cost",spell.getManaCost(l));lv.addProperty("castTime",spell.getCastTime(l));costs.add(lv);}row.add("costByLevel",costs);rows.add(row);
            }
            Files.writeString(Path.of("../audit/runtime-spells"+(Boolean.getBoolean("aetherfall.mana.baseline")?"-baseline":"-integrated")+".json"),new GsonBuilder().setPrettyPrinting().create().toJson(rows));
            if(Boolean.getBoolean("aetherfall.mana.baseline"))Files.writeString(Path.of("MANA-BASELINE-PASS.txt"),"Runtime spell registry exported: "+rows.size());
            else {
                var failures=new java.util.ArrayList<Throwable>();int casts=0,mechanics=0;
                try{casts=SpellCostChecks.run(event.getServer());}catch(Throwable error){error.printStackTrace();failures.add(error);}
                try{ManaLoginTimingChecks.run(event.getServer());}catch(Throwable error){error.printStackTrace();failures.add(error);}
                try{ManaBirthChecks.run(event.getServer());}catch(Throwable error){error.printStackTrace();failures.add(error);}
                boolean restart=Files.exists(Path.of("restart-reference.txt"));
                if(restart){try{ManaRuntimeChecks.restart(event.getServer());}catch(Throwable error){error.printStackTrace();failures.add(error);}}
                else{
                    try{mechanics=ManaMechanicChecks.run(event.getServer());}catch(Throwable error){error.printStackTrace();failures.add(error);}
                    try{ManaRuntimeChecks.run(event.getServer());}catch(Throwable error){error.printStackTrace();failures.add(error);}
                    try{DayRestChecks.run(event.getServer());}catch(Throwable error){error.printStackTrace();failures.add(error);}
                }
                if(!failures.isEmpty()){
                    Files.deleteIfExists(Path.of("restart-reference.txt"));var error=new AssertionError("Isolated mana suites failed: "+failures.stream().map(Throwable::toString).toList());failures.forEach(error::addSuppressed);throw error;
                }
                Files.writeString(Path.of("MANA-PASS.txt"),restart?"COMPLETE: actual server restart, registry and "+casts+" spell assertions.":"PHASE 1: "+mechanics+" mechanics and "+casts+" spell assertions. Run again for actual server restart.");
            }
        }catch(Throwable t){t.printStackTrace();try{Files.writeString(Path.of("MANA-FAIL.txt"),t.toString());}catch(Exception ignored){}}
        event.getServer().halt(false);
    }
}
