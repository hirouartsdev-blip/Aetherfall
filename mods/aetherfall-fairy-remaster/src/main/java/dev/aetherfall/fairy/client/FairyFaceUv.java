package dev.aetherfall.fairy.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.iafenvoy.uranus.client.model.AdvancedModelBox;
import com.iafenvoy.uranus.client.model.TabulaModelRenderUtils;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Fits existing raster artwork to individual faces without rewriting its pixels. */
final class FairyFaceUv {
    private static final String RESOURCE = "/assets/aetherfall_fairy_remaster/models/pixie_face_uv.json";
    private static final Map<String, Integer> FACE_INDEX = Map.of(
            "east", 0, "west", 1, "down", 2, "up", 3, "north", 4, "south", 5,
            "top", 2, "bottom", 3);
    private static final Map<String, Map<Integer, Rect>> MAPPING = load();

    record Rect(float u0, float v0, float u1, float v1) {}

    private FairyFaceUv() {}

    static void apply(Map<String, AdvancedModelBox> parts) {
        for (var partMapping : MAPPING.entrySet()) {
            AdvancedModelBox part = parts.get(partMapping.getKey());
            if (part == null) throw new IllegalArgumentException("Unknown fairy UV part: " + partMapping.getKey());
            for (var box : part.cubeList) {
                for (var faceMapping : partMapping.getValue().entrySet()) {
                    remap(box.quads[faceMapping.getKey()], faceMapping.getValue());
                }
            }
        }
    }

    static void remap(TabulaModelRenderUtils.TexturedQuad quad, Rect rect) {
        float uMin = Float.POSITIVE_INFINITY, vMin = Float.POSITIVE_INFINITY;
        float uMax = Float.NEGATIVE_INFINITY, vMax = Float.NEGATIVE_INFINITY;
        for (var vertex : quad.vertexPositions) {
            uMin = Math.min(uMin, vertex.textureU);
            uMax = Math.max(uMax, vertex.textureU);
            vMin = Math.min(vMin, vertex.textureV);
            vMax = Math.max(vMax, vertex.textureV);
        }
        for (int i = 0; i < quad.vertexPositions.length; i++) {
            var vertex = quad.vertexPositions[i];
            float fu = uMax == uMin ? 0 : (vertex.textureU - uMin) / (uMax - uMin);
            float fv = vMax == vMin ? 0 : (vertex.textureV - vMin) / (vMax - vMin);
            quad.vertexPositions[i] = vertex.setTextureUV(
                    rect.u0 + (rect.u1 - rect.u0) * fu,
                    rect.v0 + (rect.v1 - rect.v0) * fv);
        }
    }

    private static Map<String, Map<Integer, Rect>> load() {
        try (InputStream stream = FairyFaceUv.class.getResourceAsStream(RESOURCE)) {
            // Allows geometry-only development; a release must include its UV mapping and textures together.
            if (stream == null) return Map.of();
            JsonObject root = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var size = root.getAsJsonArray(root.has("sourceSize") ? "sourceSize" : "textureSize");
            float width = size.get(0).getAsFloat();
            float height = size.get(1).getAsFloat();
            if (!(width > 0 && height > 0 && Float.isFinite(width) && Float.isFinite(height))) {
                throw new IllegalArgumentException("Invalid fairy texture size");
            }
            Map<String, Map<Integer, Rect>> parts = new HashMap<>();
            for (var part : root.getAsJsonObject("parts").entrySet()) {
                Map<Integer, Rect> faces = new HashMap<>();
                for (var face : part.getValue().getAsJsonObject().entrySet()) {
                    Integer index = FACE_INDEX.get(face.getKey());
                    if (index == null) throw new IllegalArgumentException("Unknown fairy face: " + face.getKey());
                    var values = face.getValue().getAsJsonArray();
                    if (values.size() != 4) throw new IllegalArgumentException("Fairy face rectangle needs four coordinates");
                    float[] r = new float[4];
                    for (int i = 0; i < 4; i++) {
                        r[i] = values.get(i).getAsFloat() / (i % 2 == 0 ? width : height);
                        if (!Float.isFinite(r[i]) || r[i] < 0 || r[i] > 1) {
                            throw new IllegalArgumentException("Fairy face rectangle outside texture");
                        }
                    }
                    faces.put(index, new Rect(r[0], r[1], r[2], r[3]));
                }
                parts.put(part.getKey(), Map.copyOf(faces));
            }
            return Map.copyOf(parts);
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load fairy face UV mapping", failure);
        }
    }
}
