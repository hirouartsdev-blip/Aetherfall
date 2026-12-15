package dev.aetherfall.expeditions.smoke;

import com.google.gson.*;
import java.nio.file.*;
import net.minecraft.core.registries.BuiltInRegistries;
import dev.aetherfall.expeditions.RareLoot;

/** Test-only inventory of registered items, including mods without item translations. */
public final class RuntimeAudit {
    public static void write(net.minecraft.server.MinecraftServer server) throws Exception {
        var list=new JsonArray();
        for(var item:BuiltInRegistries.ITEM){
            var row=new JsonObject();row.addProperty("id",BuiltInRegistries.ITEM.getKey(item).toString());row.addProperty("class",item.getClass().getName());
            try{
                var stack=item.getDefaultInstance();row.addProperty("translationKey",stack.getDescriptionId());row.addProperty("defaultRarity",stack.getRarity().name());row.addProperty("maxStack",stack.getMaxStackSize());row.addProperty("maxDamage",stack.getMaxDamage());row.addProperty("expeditionRareDefault",RareLoot.isRare(stack));
                var components=new JsonArray();for(var type:stack.getComponents().keySet()){var key=BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);if(key!=null)components.add(key.toString());}row.add("defaultComponents",components);
            }catch(Throwable error){row.addProperty("inspectionError",error.toString());}
            list.add(row);
        }
        Files.writeString(Path.of("runtime-items.json"),new GsonBuilder().setPrettyPrinting().create().toJson(list));
        var spells=new JsonArray();for(var spell:io.redspace.ironsspellbooks.api.registry.SpellRegistry.getEnabledSpells()){
            var row=new JsonObject();row.addProperty("id",spell.getSpellResource().toString());row.addProperty("class",spell.getClass().getName());row.addProperty("configuredMaxLevel",spell.getMaxLevel());row.addProperty("configuredMaxLevelRarity",spell.getRarity(spell.getMaxLevel()).name());
            var defaults=spell.getDefaultConfig();row.addProperty("originalDefaultMaxLevel",defaults.maxLevel);row.addProperty("originalDefaultMinRarity",defaults.minRarity.name());spells.add(row);
        }
        Files.writeString(Path.of("runtime-spells.json"),new GsonBuilder().setPrettyPrinting().create().toJson(spells));
        var structures=new JsonArray();var registry=server.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        for(var id:registry.keySet().stream().sorted().toList()){
            var structure=registry.get(id);var row=new JsonObject();row.addProperty("id",id.toString());row.addProperty("class",structure.getClass().getName());row.addProperty("generatorType",String.valueOf(BuiltInRegistries.STRUCTURE_TYPE.getKey(structure.type())));row.addProperty("step",structure.step().name());row.addProperty("adapterValidated",dev.aetherfall.expeditions.NativeAdapter.supported(id.toString()));structures.add(row);
        }
        Files.writeString(Path.of("runtime-structures.json"),new GsonBuilder().setPrettyPrinting().create().toJson(structures));
    }
}
