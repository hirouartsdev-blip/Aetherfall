package dev.aetherfall.mana.cost;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.redspace.ironsspellbooks.api.config.SpellConfigManager;
import io.redspace.ironsspellbooks.api.config.SpellConfigParameter;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import net.neoforged.fml.loading.FMLPaths;

/** Replaces only the native quoted base; native payment, events, recasts and Arcanum tuning stay authoritative. */
public final class SpellCosts {
    private static final Map<String,int[]> COSTS = load();
    private static final ArcanumContext ARCANUM = new ArcanumContext();

    public static OptionalInt quote(AbstractSpell spell, int level) {
        if (Boolean.getBoolean("aetherfall.mana.baseline")) return OptionalInt.empty();
        String id=spell.getSpellId();
        if (id.equals("arcane_ward:mana_transfer")) return OptionalInt.of(0);
        OptionalInt scoped=ARCANUM.current(id,level);
        if (scoped.isPresent()) return scoped;
        int[] levels=COSTS.get(id);
        if (levels==null) return OptionalInt.empty();
        int base=levels[Math.clamp(level-1,0,levels.length-1)];
        double multiplier=SpellConfigManager.getSpellConfigValue(spell,SpellConfigParameter.MANA_MULTIPLIER);
        if (!Double.isFinite(multiplier)||multiplier<0) throw new IllegalStateException("Invalid mana multiplier for "+id);
        return OptionalInt.of((int)Math.min(Integer.MAX_VALUE,Math.ceil(base*multiplier-1e-9)));
    }

    public static Map<String,int[]> configuredCosts() {
        Map<String,int[]> copy=new LinkedHashMap<>(); COSTS.forEach((k,v)->copy.put(k,v.clone())); return Map.copyOf(copy);
    }
    private static Map<String,int[]> load() {
        try (Reader reader=new InputStreamReader(java.util.Objects.requireNonNull(SpellCosts.class.getResourceAsStream("/data/aetherfall_mana/spell_costs.json")),StandardCharsets.UTF_8)) {
            Map<String,int[]> result=parse(JsonParser.parseReader(reader).getAsJsonObject());
            Path override=FMLPaths.CONFIGDIR.get().resolve("aetherfall-mana-costs.json");
            if (Files.isRegularFile(override)) try(Reader r=Files.newBufferedReader(override,StandardCharsets.UTF_8)) { result.putAll(parse(JsonParser.parseReader(r).getAsJsonObject())); }
            result.put("arcane_ward:mana_transfer",new int[]{0});
            return Map.copyOf(result);
        } catch (Exception failure) { throw new IllegalStateException("Cannot load the explicit mana cost catalogue",failure); }
    }
    private static Map<String,int[]> parse(JsonObject root) {
        Map<String,int[]> result=new LinkedHashMap<>();
        if (root.get("schemaVersion").getAsInt()!=1) throw new IllegalArgumentException("Unsupported mana-cost schema");
        for (var entry:root.getAsJsonObject("spells").entrySet()) {
            if(!entry.getKey().matches("[a-z0-9_.-]+:[a-z0-9/._-]+")) throw new IllegalArgumentException("Invalid spell ID");
            var array=entry.getValue().getAsJsonArray();
            if(array.isEmpty()||array.size()>100) throw new IllegalArgumentException("Invalid cost level count");
            int[] values=new int[array.size()];
            for(int i=0;i<values.length;i++) {
                JsonElement e=array.get(i); double value=e.getAsDouble();
                if(!Double.isFinite(value)||value!=Math.rint(value)||value<0||value>1000000) throw new IllegalArgumentException("Invalid spell cost for "+entry.getKey());
                values[i]=(int)value;
            }
            result.put(entry.getKey(),values);
        }
        return result;
    }
    /** Reflection keeps Arcanum optional without changing its classes or owning another cost context. */
    private static final class ArcanumContext {
        private final Method current,spellId,level,manaCost;
        ArcanumContext() {
            Method c=null,i=null,l=null,m=null;
            try {
                Class<?> context=Class.forName("dev.arcanum.irons.tuning.IronManaCostContext");
                Class<?> snapshot=Class.forName("dev.arcanum.irons.tuning.IronManaCostContext$Snapshot");
                c=context.getMethod("current");i=snapshot.getMethod("spellId");l=snapshot.getMethod("level");m=snapshot.getMethod("manaCost");
            } catch(ClassNotFoundException absent) { /* Iron-only installation. */ }
              catch(ReflectiveOperationException incompatible) { throw new IllegalStateException("Unsupported Arcanum cost-context API",incompatible); }
            current=c;spellId=i;level=l;manaCost=m;
        }
        OptionalInt current(String id,int spellLevel) {
            if(current==null) return OptionalInt.empty();
            try {
                Optional<?> snapshot=(Optional<?>)current.invoke(null);
                if(snapshot.isEmpty()) return OptionalInt.empty();
                Object s=snapshot.get();
                return id.equals(spellId.invoke(s))&&spellLevel==(int)level.invoke(s)?OptionalInt.of((int)manaCost.invoke(s)):OptionalInt.empty();
            } catch(ReflectiveOperationException failure) { throw new IllegalStateException("Cannot inspect authoritative Arcanum quote",failure); }
        }
    }
    private SpellCosts(){}
}
