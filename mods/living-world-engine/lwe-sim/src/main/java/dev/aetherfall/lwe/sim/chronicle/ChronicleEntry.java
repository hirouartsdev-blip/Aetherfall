package dev.aetherfall.lwe.sim.chronicle;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;
import dev.aetherfall.lwe.sim.space.Location;

import java.util.Optional;
import java.util.UUID;

/**
 * Um acontecimento da crônica do mundo: "uma casa nova ficou pronta em Vale Verde".
 *
 * @param id         número crescente (a ordem em que foi registrado)
 * @param settlement povoado onde aconteceu (vazio para notícias de facção, como guerra)
 * @param faction    facção envolvida, se houver
 * @param text       frase pronta em português, que o NPC repete
 * @param importance 1 a 3: quão longe a notícia viaja
 */
public record ChronicleEntry(long id, long tick, NewsKind kind, Optional<UUID> settlement, Optional<Key> faction,
                             Optional<Location> where, String text, int importance) {
    public static final Codec<ChronicleEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("id").forGetter(ChronicleEntry::id),
            Codec.LONG.fieldOf("tick").forGetter(ChronicleEntry::tick),
            NewsKind.CODEC.fieldOf("kind").forGetter(ChronicleEntry::kind),
            Codecs.UUID_CODEC.optionalFieldOf("settlement").forGetter(ChronicleEntry::settlement),
            Key.CODEC.optionalFieldOf("faction").forGetter(ChronicleEntry::faction),
            Location.CODEC.optionalFieldOf("where").forGetter(ChronicleEntry::where),
            Codec.STRING.fieldOf("text").forGetter(ChronicleEntry::text),
            Codec.intRange(1, 3).optionalFieldOf("importance", 1).forGetter(ChronicleEntry::importance)
    ).apply(i, ChronicleEntry::new));

    public ChronicleEntry {
        importance = Math.max(1, Math.min(3, importance));
    }
}
