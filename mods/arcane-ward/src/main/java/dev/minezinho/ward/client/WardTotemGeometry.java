package dev.minezinho.ward.client;

import com.google.gson.JsonParser;
import dev.minezinho.ward.WardMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Canonical geometry shared by the runtime mesh and the textured Blender preview. */
final class WardTotemGeometry {
    record Box(float[] from,float[] to,float[] side,float[] top){}
    record Crystal(double radius,double bottom,double lower,double upper,double top,int alpha){}
    record Ring(double radius,double height,double tilt,double turnRate,int rgb,int alpha){}
    record Runes(int count,double bottom,double spacing,double height){}
    record Model(List<Box> boxes,List<Crystal> crystals,List<Ring> rings,Runes runes,double floatAmplitude){}
    static Model load(){
        var file=ResourceLocation.fromNamespaceAndPath(WardMod.MOD_ID,"meshes/totem.json");
        try(var reader=new InputStreamReader(Minecraft.getInstance().getResourceManager().getResourceOrThrow(file).open(),StandardCharsets.UTF_8)){
            var model=JsonParser.parseReader(reader).getAsJsonObject();var elements=model.getAsJsonArray("boxes");
            var result=new ArrayList<Box>();
            for(var value:elements){var e=value.getAsJsonObject();result.add(new Box(array(e.getAsJsonArray("from")),array(e.getAsJsonArray("to")),array(e.getAsJsonArray("uvSide")),array(e.getAsJsonArray("uvTop"))));}
            var crystals=new ArrayList<Crystal>();
            for(var value:model.getAsJsonArray("crystals")){var e=value.getAsJsonObject();crystals.add(new Crystal(e.get("radius").getAsDouble(),e.get("bottom").getAsDouble(),e.get("lower").getAsDouble(),e.get("upper").getAsDouble(),e.get("top").getAsDouble(),e.get("alpha").getAsInt()));}
            var rings=new ArrayList<Ring>();
            for(var value:model.getAsJsonArray("rings")){var e=value.getAsJsonObject();rings.add(new Ring(e.get("radius").getAsDouble(),e.get("height").getAsDouble(),e.get("tilt").getAsDouble(),e.get("turnRate").getAsDouble(),e.get("rgb").getAsInt(),e.get("alpha").getAsInt()));}
            var runes=model.getAsJsonObject("runes");
            return new Model(List.copyOf(result),List.copyOf(crystals),List.copyOf(rings),new Runes(runes.get("count").getAsInt(),runes.get("bottom").getAsDouble(),runes.get("spacing").getAsDouble(),runes.get("height").getAsDouble()),model.get("floatAmplitude").getAsDouble());
        }catch(Exception e){throw new IllegalStateException("Unable to load Arcane Ward totem geometry",e);}
    }
    private static float[] array(com.google.gson.JsonArray a){float[] result=new float[a.size()];for(int i=0;i<a.size();i++)result[i]=a.get(i).getAsFloat();return result;}
    private WardTotemGeometry(){}
}
