package dev.aetherfall.lwe.sim.magic;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * O que um mago sabe: a experiência em magia ({@link #arcana()}) e as magias que ele já aprendeu, na ordem em que
 * aprendeu. Cada Persona tem o seu; quem nunca estudou tem um vazio.
 */
public final class Grimoire {
    public static final Codec<Grimoire> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("arcana", 0).forGetter(Grimoire::arcana),
            Codec.STRING.listOf().optionalFieldOf("spells", List.of()).forGetter(Grimoire::spells)
    ).apply(i, Grimoire::new));

    private int arcana;
    private final List<String> spells;

    public Grimoire() { this(0, List.of()); }

    public Grimoire(int arcana, List<String> spells) {
        this.arcana = Math.max(0, arcana);
        this.spells = new ArrayList<>(spells);
    }

    public int arcana() { return arcana; }
    public List<String> spells() { return Collections.unmodifiableList(spells); }
    public boolean knows(String spell) { return spells.contains(spell); }
    public boolean empty() { return arcana == 0 && spells.isEmpty(); }

    public void addArcana(int points) { arcana = Math.max(0, arcana + points); }

    /** Aprende uma magia. Devolve false se já sabia. */
    public boolean learn(String spell) {
        if (spells.contains(spell)) return false;
        spells.add(spell);
        return true;
    }

    /** Esquece uma magia (o mod que a trazia saiu do servidor). */
    public boolean forget(String spell) { return spells.remove(spell); }
}
