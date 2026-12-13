package dev.aetherfall.lwe.sim;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.VersionedCodec;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class KeyAndCodecTest {
    @Test
    void keyParsesAndRejects() {
        assertEquals(Key.of("livingworld", "goblin"), Key.parse("livingworld:goblin"));
        assertEquals(Key.of("minecraft", "zombie"), Key.parse("zombie"));
        assertTrue(Key.read("Goblin").error().isPresent(), "maiúsculas não são aceitas");
        assertTrue(Key.read("a:b c").error().isPresent());
        assertEquals("\"livingworld:goblin\"", Key.CODEC.encodeStart(JsonOps.INSTANCE, Key.lwe("goblin")).getOrThrow().toString());
    }

    record V2(String name, int population) {
        static final Codec<V2> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(V2::name),
                Codec.INT.fieldOf("population").forGetter(V2::population)
        ).apply(i, V2::new));
    }

    /** v1 chamava o campo de "pop"; v2 renomeou para "population". */
    static final UnaryOperator<Dynamic<?>> RENAME_POP = d -> rename(d);

    private static <T> Dynamic<T> rename(Dynamic<T> d) {
        Dynamic<T> pop = d.get("pop").orElseEmptyMap();
        return d.remove("pop").set("population", pop);
    }

    @Test
    void versionedCodecRoundTripsAndMigrates() {
        VersionedCodec<V2> codec = VersionedCodec.of(V2.CODEC, 2, Map.of(1, RENAME_POP));
        JsonElement saved = codec.encodeStart(JsonOps.INSTANCE, new V2("Brejo", 12)).getOrThrow();
        assertEquals(2, saved.getAsJsonObject().get("schema").getAsInt());
        assertEquals(new V2("Brejo", 12), codec.parse(JsonOps.INSTANCE, saved).getOrThrow());

        JsonElement old = JsonParser.parseString("{\"schema\":1,\"data\":{\"name\":\"Brejo\",\"pop\":7}}");
        assertEquals(new V2("Brejo", 7), codec.parse(JsonOps.INSTANCE, old).getOrThrow());
    }

    @Test
    void versionedCodecRefusesNewerAndUnversionedData() {
        VersionedCodec<V2> codec = VersionedCodec.of(V2.CODEC, 2, Map.of(1, RENAME_POP));
        DataResult<V2> newer = codec.parse(JsonOps.INSTANCE, JsonParser.parseString("{\"schema\":3,\"data\":{}}"));
        assertTrue(newer.error().isPresent());
        assertTrue(newer.error().get().message().contains("mais nova"));
        JsonObject noSchema = new JsonObject();
        noSchema.addProperty("name", "x");
        assertTrue(codec.parse(JsonOps.INSTANCE, noSchema).error().isPresent());
    }

    @Test
    void versionedCodecRequiresEveryMigration() {
        assertThrows(IllegalArgumentException.class, () -> VersionedCodec.of(V2.CODEC, 3, Map.of(1, RENAME_POP)));
    }
}
