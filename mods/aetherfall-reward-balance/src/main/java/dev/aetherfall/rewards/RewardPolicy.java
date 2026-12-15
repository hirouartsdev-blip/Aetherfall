package dev.aetherfall.rewards;

import com.google.gson.*;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class RewardPolicy {
    public enum Tier { COMMON, PROGRESSION, STRONG, EXCEPTIONAL }
    public static final Set<String> PROTECTED=Set.of("irons_spellbooks:arcane_essence","irons_spellbooks:cinder_essence");
    public record Classification(Tier tier, boolean affixOnly, String rule) { }
    private final JsonObject json;
    private final Map<String,Tier> ids=new HashMap<>();
    private final Map<String,Tier> classIds=new HashMap<>();
    public RewardPolicy(JsonObject json) {
        this.json=json;
        if(json.get("schema").getAsInt()!=1)throw new IllegalArgumentException("Unsupported reward policy");
        if(cap()<0||cap()>10||strongCap()<0||strongCap()>5||exceptionalCap()<0||exceptionalCap()>2||lesserCap()<0||lesserCap()>10)throw new IllegalArgumentException("Expedition caps: total 0..10, strong 0..5, exceptional 0..2, lesser 0..10");
        for(var e:json.getAsJsonObject("items").entrySet()) {
            ResourceLocation.parse(e.getKey());ids.put(e.getKey(),Tier.valueOf(e.getValue().getAsString()));
        }
        for(var e:json.getAsJsonObject("classes").entrySet()) classIds.put(e.getKey(),Tier.valueOf(e.getValue().getAsString()));
        for(var e:json.getAsJsonObject("retention").entrySet()) {
            for(JsonElement v:e.getValue().getAsJsonArray()) if(v.getAsDouble()<0||v.getAsDouble()>1) throw new IllegalArgumentException("Invalid retention");
            if(e.getValue().getAsJsonArray().size()!=6)throw new IllegalArgumentException("Six difficulty entries required");
        }
    }
    public static RewardPolicy load(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        if(!Files.exists(path))try(var in=RewardPolicy.class.getResourceAsStream("/default-policy.json")) {
            if(in==null)throw new IOException("Missing default policy");Files.copy(in,path);
        }
        return new RewardPolicy(JsonParser.parseString(Files.readString(path,StandardCharsets.UTF_8)).getAsJsonObject());
    }
    public int cap(){return json.get("expeditionCap").getAsInt();}
    public int strongCap(){return json.get("strongCap").getAsInt();}
    public int exceptionalCap(){return json.get("exceptionalCap").getAsInt();}
    public int lesserCap(){return json.has("lesserCap")?json.get("lesserCap").getAsInt():5;}
    public double probability(Tier tier,int difficulty){return json.getAsJsonObject("retention").getAsJsonArray(tier.name()).get(difficulty).getAsDouble();}
    public JsonObject json(){return json.deepCopy();}
    @SuppressWarnings({"unchecked","rawtypes"})
    public static JsonElement component(ItemStack stack,String id,ServerLevel level) {
        DataComponentType type=BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.parse(id));
        if(type==null||!stack.has(type)||type.codec()==null)return JsonNull.INSTANCE;
        Object value=stack.get(type);
        return (JsonElement)type.codec().encodeStart(level.registryAccess().createSerializationContext(JsonOps.INSTANCE),value).result().orElse(JsonNull.INSTANCE);
    }
    public Classification classify(ItemStack stack,ServerLevel level) {
        String id=BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if(PROTECTED.contains(id)||stack.isEmpty())return new Classification(Tier.COMMON,false,"protected");
        Tier base=ids.getOrDefault(id,Tier.COMMON);String rule=ids.containsKey(id)?"id":"unclassified";
        for(Class<?> c=ids.containsKey(id)?null:stack.getItem().getClass();c!=null;c=c.getSuperclass()) {
            Tier t=classIds.get(c.getName());if(t!=null&&t.ordinal()>base.ordinal()){base=t;rule="class:"+c.getName();}
        }
        if(!ids.containsKey(id)&&json.has("interfaces"))for(var entry:json.getAsJsonObject("interfaces").entrySet()) {
            if(implementsNamed(stack.getItem().getClass(),entry.getKey())){Tier t=Tier.valueOf(entry.getValue().getAsString());if(t.ordinal()>base.ordinal()){base=t;rule="interface:"+entry.getKey();}}
        }
        for(JsonElement element:json.getAsJsonArray("tags")) {
            JsonObject tag=element.getAsJsonObject();
            if(stack.is(TagKey.create(Registries.ITEM,ResourceLocation.parse(tag.get("tag").getAsString())))) {
                Tier tier=Tier.valueOf(tag.get("tier").getAsString());if(tier.ordinal()>base.ordinal()){base=tier;rule="tag:"+tag.get("tag").getAsString();}
            }
        }
        Tier original=base;
        var enchantments=stack.getOrDefault(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        var stored=stack.getOrDefault(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        if(!enchantments.isEmpty()||!stored.isEmpty()) {
            Tier enchanted=Tier.PROGRESSION;
            for(var set:List.of(enchantments,stored))for(var enchant:set.entrySet()){
                Tier candidate=enchant.getIntValue()>=8?Tier.EXCEPTIONAL:enchant.getIntValue()>=5?Tier.STRONG:Tier.PROGRESSION;
                String key=enchant.getKey().unwrapKey().map(k->k.location().toString()).orElse("");
                if(json.has("powerfulEnchantments")&&json.getAsJsonObject("powerfulEnchantments").has(key)){Tier configured=Tier.valueOf(json.getAsJsonObject("powerfulEnchantments").get(key).getAsString());if(configured.ordinal()>candidate.ordinal())candidate=configured;}
                if(candidate.ordinal()>enchanted.ordinal())enchanted=candidate;
            }
            if(enchanted.ordinal()>base.ordinal()){base=enchanted;rule="enchantments";}
        }
        if(json.has("attributeThresholds"))for(var attribute:stack.getAttributeModifiers().modifiers()) {
            String key=BuiltInRegistries.ATTRIBUTE.getKey(attribute.attribute().value()).toString();var thresholds=json.getAsJsonObject("attributeThresholds");
            if(thresholds.has(key)) {
                var threshold=thresholds.getAsJsonObject(key);
                double amount=attribute.modifier().amount();
                if(key.equals("minecraft:generic.max_health")&&attribute.modifier().operation()!=net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE)amount*=20;
                if(amount>=threshold.get("minimum").getAsDouble()) {
                    Tier tier=Tier.valueOf(threshold.get("tier").getAsString());if(tier.ordinal()>base.ordinal()){base=tier;rule="attribute:"+key;}
                    if(threshold.has("exceptional")&&amount>=threshold.get("exceptional").getAsDouble()){base=Tier.EXCEPTIONAL;rule="attribute:"+key;}
                }
            }
        }
        for(JsonElement element:json.getAsJsonArray("components")) {
            JsonObject predicate=element.getAsJsonObject();JsonElement actual=component(stack,predicate.get("component").getAsString(),level);
            JsonElement nonEmpty=actual;
            if(predicate.has("nonEmpty")&&predicate.get("nonEmpty").isJsonPrimitive()&&predicate.get("nonEmpty").getAsJsonPrimitive().isString())nonEmpty=actual.isJsonObject()?actual.getAsJsonObject().get(predicate.get("nonEmpty").getAsString()):JsonNull.INSTANCE;
            boolean populated=nonEmpty!=null&&!nonEmpty.isJsonNull()&&(!nonEmpty.isJsonObject()||nonEmpty.getAsJsonObject().size()>0)&&(!nonEmpty.isJsonArray()||nonEmpty.getAsJsonArray().size()>0);
            if(!actual.isJsonNull()&&(!predicate.has("nonEmpty")||populated)&&(!predicate.has("contains")||contains(actual,predicate.get("contains")))) {
                Tier tier=Tier.valueOf(predicate.get("tier").getAsString());if(tier.ordinal()>base.ordinal()){base=tier;rule="component:"+predicate.get("component").getAsString();}
            }
        }
        if(net.neoforged.fml.ModList.get().isLoaded("irons_spellbooks")) {
            Tier spell=SpellQuality.classify(stack,json.getAsJsonObject("spells"));
            if(spell.ordinal()>base.ordinal()){base=spell;rule="spell-components";}
        }
        return new Classification(base,original==Tier.COMMON&&!component(stack,"apotheosis:affixes",level).isJsonNull(),rule);
    }
    public static boolean contains(JsonElement actual,JsonElement expected) {
        if(expected.isJsonObject()) {
            if(!actual.isJsonObject())return false;
            for(var e:expected.getAsJsonObject().entrySet()) if(!actual.getAsJsonObject().has(e.getKey())||!contains(actual.getAsJsonObject().get(e.getKey()),e.getValue()))return false;
            return true;
        }
        if(expected.isJsonArray()) {
            if(!actual.isJsonArray())return false;
            for(var e:expected.getAsJsonArray()) {boolean found=false;for(var a:actual.getAsJsonArray())if(contains(a,e)){found=true;break;}if(!found)return false;}
            return true;
        }
        return expected.equals(actual);
    }
    private static boolean implementsNamed(Class<?> type,String name){if(type==null)return false;for(var iface:type.getInterfaces())if(iface.getName().equals(name)||implementsNamed(iface,name))return true;return implementsNamed(type.getSuperclass(),name);}
}
