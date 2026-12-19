package dev.arcanum.irons.client.combatclash;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

/** Optional, client-only overrides exported from Blockbench and refreshed by the normal F3+T reload. */
public final class CombatClashPoseLibrary {
    public static final ResourceLocation RESOURCE = ResourceLocation.fromNamespaceAndPath("arcanum", "combat_poses/poses.json");
    private static final Pattern POSE_KEY = Pattern.compile("[a-z0-9_]{1,64}");
    private static final int MAX_BYTES = 1_048_576;
    private static volatile Map<String, Clip> clips = Map.of();

    /** Rotations use ModelPart Euler degrees; directions use model axes; grips use camera-space blocks. */
    public record Vector(float x, float y, float z) { }
    /**
     * A null channel retains the corresponding procedural pose. Values are canonical right-handed.
     * Part positions and bladePosition are pixel offsets; bladeAnchor is an absolute model-root pixel
     * coordinate (neck/head pivot Y=0, feet Y=24) and takes priority over the bladePosition offset.
     */
    public record Frame(Vector mainArm, Vector supportArm, Vector body, Vector rightLeg, Vector leftLeg,
                        Vector blade, Vector mainGrip, Vector supportGrip,
                        Vector mainArmPosition, Vector supportArmPosition, Vector bodyPosition,
                        Vector rightLegPosition, Vector leftLegPosition, Vector bladeNormal, Vector bladePosition,
                        Vector bladeAnchor, Vector head, Vector headPosition) { }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(
                (ResourceManagerReloadListener) CombatClashPoseLibrary::reload));
    }

    /** Time is in seconds. Looping clips wrap; non-looping clips hold the last authored value. */
    public static Frame sample(String key, float seconds) {
        Clip clip = clips.get(key);
        return clip == null || !Float.isFinite(seconds) ? null : clip.sample(seconds, true);
    }

    /** Server phase progress drives charge/plunge/recovery without depending on player age or looping. */
    public static Frame sampleProgress(String key, float progress) {
        Clip clip = clips.get(key);
        return clip == null || !Float.isFinite(progress) ? null : clip.sample(Math.clamp(progress, 0, 1) * clip.length, false);
    }

    public static int loadedPoseCount() { return clips.size(); }
    /** Missing clips and static poses have length zero. */
    public static float getLength(String key) {
        Clip clip = clips.get(key);
        return clip == null ? 0 : clip.length;
    }

    private static void reload(ResourceManager manager) {
        Map<String, Clip> next = Map.of();
        var resource = manager.getResource(RESOURCE);
        if (resource.isPresent()) {
            try (var input = resource.get().open()) {
                byte[] bytes = input.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) throw new IllegalArgumentException("file exceeds 1 MiB");
                next = parseDocument(JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)),
                        warning -> LogUtils.getLogger().warn("Arcanum combat poses: {}", warning));
            } catch (IOException | RuntimeException error) {
                LogUtils.getLogger().warn("Arcanum combat poses: ignoring {} from {}: {}", RESOURCE,
                        resource.get().sourcePackId(), error.getMessage());
            }
        }
        // Missing/removed/invalid packs clear old overrides; an immutable snapshot is swapped once per reload.
        clips = next;
        if (resource.isPresent()) LogUtils.getLogger().info("Arcanum combat poses: loaded {} overrides from {}", clips.size(), resource.get().sourcePackId());
    }

    static Map<String, Clip> parseDocument(JsonElement document, Consumer<String> warning) {
        JsonObject root = object(document, "document");
        float version = number(root.get("version"), "version");
        if (version != 1) throw new IllegalArgumentException("unsupported version " + version);
        JsonObject poses = object(root.get("poses"), "poses");
        if (poses.size() > 64) throw new IllegalArgumentException("too many poses");
        Map<String, Clip> result = new HashMap<>();
        for (var entry : poses.entrySet()) {
            String key = entry.getKey();
            if (!POSE_KEY.matcher(key).matches()) { warning.accept("invalid pose key " + key); continue; }
            try {
                result.put(key, parseClip(object(entry.getValue(), key)));
            } catch (RuntimeException error) {
                warning.accept("ignoring " + key + ": " + error.getMessage());
            }
        }
        return Map.copyOf(result);
    }

    private static Clip parseClip(JsonObject pose) {
        float length = number(pose.get("length"), "length");
        if (length < 0 || length > 120) throw new IllegalArgumentException("length must be 0..120 seconds");
        JsonElement loopValue = pose.get("loop");
        if (loopValue == null || !loopValue.isJsonPrimitive() || !loopValue.getAsJsonPrimitive().isBoolean())
            throw new IllegalArgumentException("loop must be a boolean");
        JsonElement keyframeValue = pose.get("keyframes");
        if (keyframeValue == null || !keyframeValue.isJsonArray()) throw new IllegalArgumentException("keyframes must be an array");
        JsonArray keyframes = keyframeValue.getAsJsonArray();
        if (keyframes.isEmpty() || keyframes.size() > 4096) throw new IllegalArgumentException("keyframes must contain 1..4096 entries");
        Map<Channel, List<Key>> keys = new EnumMap<>(Channel.class);
        float previous = -1;
        for (JsonElement keyframe : keyframes) {
            JsonObject frame = object(keyframe, "keyframe");
            float time = number(frame.get("time"), "time");
            if (time < 0 || time > length || time <= previous) throw new IllegalArgumentException("keyframe times must increase strictly within 0..length");
            previous = time;
            boolean channelSeen = false;
            for (String field : frame.keySet())
                if (!field.equals("time") && Channel.fromName(field) == null) throw new IllegalArgumentException("unknown keyframe channel " + field);
            for (Channel channel : Channel.values()) {
                if (!frame.has(channel.jsonName)) continue;
                Vector vector = vector(frame.get(channel.jsonName), channel);
                keys.computeIfAbsent(channel, ignored -> new ArrayList<>()).add(new Key(time, vector));
                channelSeen = true;
            }
            if (!channelSeen) throw new IllegalArgumentException("keyframe has no pose channels");
        }
        Map<Channel, Track> tracks = new EnumMap<>(Channel.class);
        keys.forEach((channel, values) -> tracks.put(channel, new Track(List.copyOf(values))));
        return new Clip(length, loopValue.getAsBoolean(), Map.copyOf(tracks));
    }

    private static Vector vector(JsonElement element, Channel channel) {
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() != 3)
            throw new IllegalArgumentException(channel.jsonName + " must have exactly three numbers");
        JsonArray array = element.getAsJsonArray();
        float x = number(array.get(0), channel.jsonName), y = number(array.get(1), channel.jsonName), z = number(array.get(2), channel.jsonName);
        float bound = channel.direction() ? 1_000_000 : channel == Channel.BLADE_ANCHOR ? 64 : channel.position() ? 16
                : channel == Channel.MAIN_GRIP || channel == Channel.SUPPORT_GRIP ? 8 : 36_000;
        if (Math.abs(x) > bound || Math.abs(y) > bound || Math.abs(z) > bound)
            throw new IllegalArgumentException(channel.jsonName + " exceeds supported range");
        if (channel.direction() && x * x + y * y + z * z < .000001F)
            throw new IllegalArgumentException(channel.jsonName + " direction must not be zero");
        return new Vector(x, y, z);
    }

    private static float number(JsonElement element, String name) {
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException(name + " must be a number");
        float value = element.getAsFloat();
        if (!Float.isFinite(value)) throw new IllegalArgumentException(name + " must be finite");
        return value;
    }
    private static JsonObject object(JsonElement element, String name) {
        if (element == null || !element.isJsonObject()) throw new IllegalArgumentException(name + " must be an object");
        return element.getAsJsonObject();
    }

    private enum Channel {
        MAIN_ARM("main_arm"), SUPPORT_ARM("support_arm"), BODY("body"), RIGHT_LEG("right_leg"), LEFT_LEG("left_leg"),
        BLADE("blade"), MAIN_GRIP("main_grip"), SUPPORT_GRIP("support_grip"),
        MAIN_ARM_POSITION("main_arm_position"), SUPPORT_ARM_POSITION("support_arm_position"), BODY_POSITION("body_position"),
        RIGHT_LEG_POSITION("right_leg_position"), LEFT_LEG_POSITION("left_leg_position"),
        BLADE_NORMAL("blade_normal"), BLADE_POSITION("blade_position"), BLADE_ANCHOR("blade_anchor"),
        HEAD("head_rotation"), HEAD_POSITION("head_position");
        final String jsonName;
        Channel(String jsonName) { this.jsonName = jsonName; }
        boolean direction() { return this == BLADE || this == BLADE_NORMAL; }
        boolean position() {
            return this == MAIN_ARM_POSITION || this == SUPPORT_ARM_POSITION || this == BODY_POSITION
                    || this == RIGHT_LEG_POSITION || this == LEFT_LEG_POSITION || this == BLADE_POSITION
                    || this == HEAD_POSITION;
        }
        static Channel fromName(String name) {
            for (Channel channel : values()) if (channel.jsonName.equals(name)) return channel;
            return null;
        }
    }
    private record Key(float time, Vector value) { }
    private record Track(List<Key> keys) {
        Vector sample(float time) {
            if (time <= keys.getFirst().time) return keys.getFirst().value;
            if (time >= keys.getLast().time) return keys.getLast().value;
            int low = 0, high = keys.size() - 1;
            while (high - low > 1) {
                int middle = (low + high) >>> 1;
                if (keys.get(middle).time <= time) low = middle; else high = middle;
            }
            Key a = keys.get(low), b = keys.get(high);
            float blend = (time - a.time) / (b.time - a.time);
            return new Vector(a.value.x + (b.value.x - a.value.x) * blend,
                    a.value.y + (b.value.y - a.value.y) * blend, a.value.z + (b.value.z - a.value.z) * blend);
        }
    }
    static final class Clip {
        final float length;
        final boolean loop;
        final Map<Channel, Track> tracks;
        Clip(float length, boolean loop, Map<Channel, Track> tracks) { this.length = length; this.loop = loop; this.tracks = tracks; }
        Frame sample(float seconds, boolean allowLoop) {
            float time = Math.max(0, seconds);
            if (allowLoop && loop && length > 0) time %= length;
            else time = Math.min(time, length);
            return new Frame(at(Channel.MAIN_ARM, time), at(Channel.SUPPORT_ARM, time), at(Channel.BODY, time),
                    at(Channel.RIGHT_LEG, time), at(Channel.LEFT_LEG, time), direction(Channel.BLADE, time),
                    at(Channel.MAIN_GRIP, time), at(Channel.SUPPORT_GRIP, time), at(Channel.MAIN_ARM_POSITION, time),
                    at(Channel.SUPPORT_ARM_POSITION, time), at(Channel.BODY_POSITION, time), at(Channel.RIGHT_LEG_POSITION, time),
                    at(Channel.LEFT_LEG_POSITION, time), direction(Channel.BLADE_NORMAL, time), at(Channel.BLADE_POSITION, time),
                    at(Channel.BLADE_ANCHOR, time), at(Channel.HEAD, time), at(Channel.HEAD_POSITION, time));
        }
        private Vector direction(Channel channel, float time) {
            Vector value = at(channel, time);
            if (value == null) return null;
            float size = (float) Math.sqrt(value.x * value.x + value.y * value.y + value.z * value.z);
            // Opposite directions can cancel at the midpoint; retain the procedural direction for that frame.
            return size > .000001F ? new Vector(value.x / size, value.y / size, value.z / size) : null;
        }
        private Vector at(Channel channel, float time) {
            Track track = tracks.get(channel);
            return track == null ? null : track.sample(time);
        }
    }
    private CombatClashPoseLibrary() { }
}
