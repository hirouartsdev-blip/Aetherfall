package dev.aetherfall.lwe.sim.culture;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * O que a cultura dos ogros guarda no save: por aldeia, o dia do último banquete e quantos bichos foram caçados hoje;
 * e os acontecimentos reais com bichos de estimação de jogadores ({@link PetIncident}). Tudo é opcional no arquivo:
 * save antigo (sem nada disso) carrega com o livro vazio.
 */
public final class OgreBook {
    /** Estado de uma aldeia. */
    public static final class Village {
        long lastFeastDay = -1, huntDay = -1;
        int killsToday;

        public long lastFeastDay() { return lastFeastDay; }

        static final Codec<Village> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.optionalFieldOf("last_feast_day", -1L).forGetter(v -> v.lastFeastDay),
                Codec.LONG.optionalFieldOf("hunt_day", -1L).forGetter(v -> v.huntDay),
                Codec.INT.optionalFieldOf("kills_today", 0).forGetter(v -> v.killsToday)
        ).apply(i, (f, h, k) -> { Village v = new Village(); v.lastFeastDay = f; v.huntDay = h; v.killsToday = k; return v; }));
    }

    public static final Codec<OgreBook> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codecs.UUID_CODEC, Village.CODEC).optionalFieldOf("villages", Map.of()).forGetter(b -> b.villages),
            PetIncident.CODEC.listOf().optionalFieldOf("pets", List.of()).forGetter(b -> b.pets)
    ).apply(i, (v, p) -> { OgreBook b = new OgreBook(); b.villages.putAll(v); b.pets.addAll(p); return b; }));

    private final Map<UUID, Village> villages = new HashMap<>();
    private final List<PetIncident> pets = new ArrayList<>();

    public Village village(UUID settlement) {
        return villages.computeIfAbsent(settlement, k -> new Village());
    }

    /** Bichos caçados hoje pela aldeia (o contador volta a zero no dia seguinte). */
    public int killsToday(UUID settlement, long day) {
        Village v = village(settlement);
        return v.huntDay == day ? v.killsToday : 0;
    }

    public void killed(UUID settlement, long day) {
        Village v = village(settlement);
        if (v.huntDay != day) { v.huntDay = day; v.killsToday = 0; }
        v.killsToday++;
    }

    public void feasted(UUID settlement, long day) {
        village(settlement).lastFeastDay = day;
    }

    /** Guarda um acontecimento real com o bicho de um jogador (no máximo 64; os mais velhos saem). */
    public void petIncident(PetIncident e) {
        pets.add(e);
        while (pets.size() > 64) pets.remove(0);
    }

    /** O acontecimento ainda não contado deste jogador nesta aldeia, se houver. */
    public Optional<PetIncident> untold(UUID player, UUID settlement) {
        return pets.stream().filter(p -> !p.told() && p.owner().equals(player) && p.settlement().equals(settlement)).findFirst();
    }

    public void told(PetIncident e) {
        int i = pets.indexOf(e);
        if (i >= 0) pets.set(i, e.asTold());
    }

    public List<PetIncident> pets() { return List.copyOf(pets); }

    public Map<UUID, Village> villages() { return Map.copyOf(villages); }
}
