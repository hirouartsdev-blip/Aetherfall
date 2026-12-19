package dev.arcanum.irons.robes.client;

import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Material definitions are shared with the geometry preview; original vanilla textures stay external. */
public final class ElementalAccessoryMaterials {
    public record Material(ResourceLocation texture, int tint, boolean dyeable) { }
    private static final Map<String, Material> MATERIALS = load();

    private static Map<String, Material> load() {
        try (var stream = ElementalAccessoryMaterials.class.getResourceAsStream(
                "/assets/arcanum/robe_accessory_materials.json")) {
            if (stream == null) throw new IllegalStateException("Missing robe accessory materials");
            var document = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, Material> materials = new HashMap<>();
            for (var entry : document.entrySet()) {
                var value = entry.getValue().getAsJsonObject();
                materials.put(entry.getKey(), new Material(ResourceLocation.parse(value.get("texture").getAsString()),
                        Integer.parseInt(value.get("tint").getAsString(), 16), value.get("dyeable").getAsBoolean()));
            }
            return Map.copyOf(materials);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Unable to read robe accessory materials", failure);
        }
    }

    public static Material forBone(String name) {
        if (!name.startsWith("elementAccessory.")) return null;
        String[] pieces = name.split("\\.", 3);
        if (pieces.length != 3) throw new IllegalArgumentException("Malformed accessory bone: " + name);
        var material = MATERIALS.get(pieces[1]);
        if (material == null) throw new IllegalArgumentException("Unknown accessory material: " + pieces[1]);
        return material;
    }

    private ElementalAccessoryMaterials() { }
}
