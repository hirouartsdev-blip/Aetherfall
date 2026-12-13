package dev.aetherfall.lwe.sim.settlement;

import com.mojang.serialization.Codec;
import dev.aetherfall.lwe.sim.build.BuildingFunction;
import dev.aetherfall.lwe.sim.id.Key;
import dev.aetherfall.lwe.sim.persist.Codecs;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nível de um assentamento: Acampamento → Aldeia → Vila → Cidade → Capital.
 *
 * <p>Para subir é preciso cumprir tudo ao mesmo tempo: moradores, casas prontas, os prédios do nível,
 * guardas e alguns dias de comida guardada. Subir dá mais espaço (raio), mais vagas de morador e pede
 * mais guardas e uma reserva maior de suprimentos. Uma vila que perde muita gente (guerra, fome) cai
 * de nível.
 *
 * @param label       nome para mostrar
 * @param residents   moradores vivos mínimos
 * @param houses      casas prontas mínimas
 * @param buildings   prédios prontos exigidos
 * @param guards      guardas que a vila mantém neste nível
 * @param foodDays    dias de comida guardada para subir para este nível
 * @param radius      raio do assentamento neste nível
 * @param maxResidents teto de moradores (quem chega depois disso vai procurar outro lugar)
 * @param supplies    reserva para quem chega e para a defesa: item → quantidade
 */
public enum SettlementTier {
    CAMP("Acampamento", 0, 0, Set.of(), 0, 0, 24, 10, Map.of()),
    HAMLET("Aldeia", 6, 2, Set.of(BuildingFunction.FARM), 1, 2, 32, 18,
            Map.of(mc("arrow"), 16, mc("cobblestone"), 32, mc("oak_log"), 16)),
    VILLAGE("Vila", 12, 4, Set.of(BuildingFunction.FARM, BuildingFunction.WORKSHOP), 2, 3, 48, 32,
            Map.of(mc("arrow"), 48, mc("cobblestone"), 64, mc("oak_log"), 32, mc("iron_ingot"), 4)),
    TOWN("Cidade", 24, 8, Set.of(BuildingFunction.FARM, BuildingFunction.WORKSHOP, BuildingFunction.WATCHTOWER), 4, 4, 64, 60,
            Map.of(mc("arrow"), 96, mc("cobblestone"), 128, mc("oak_log"), 64, mc("iron_ingot"), 12)),
    CAPITAL("Capital", 48, 15, Set.of(BuildingFunction.FARM, BuildingFunction.WORKSHOP, BuildingFunction.WATCHTOWER,
            BuildingFunction.LIBRARY, BuildingFunction.TEMPLE), 8, 5, 96, 120,
            Map.of(mc("arrow"), 192, mc("cobblestone"), 256, mc("oak_log"), 128, mc("iron_ingot"), 32));

    public static final Codec<SettlementTier> CODEC = Codecs.enumCodec(SettlementTier.class);

    private final String label;
    private final int residents, houses, guards, foodDays, radius, maxResidents;
    private final Set<BuildingFunction> buildings;
    private final Map<Key, Integer> supplies;

    SettlementTier(String label, int residents, int houses, Set<BuildingFunction> buildings, int guards, int foodDays,
                   int radius, int maxResidents, Map<Key, Integer> supplies) {
        this.label = label;
        this.residents = residents;
        this.houses = houses;
        this.buildings = buildings;
        this.guards = guards;
        this.foodDays = foodDays;
        this.radius = radius;
        this.maxResidents = maxResidents;
        this.supplies = supplies;
    }

    private static Key mc(String path) { return new Key("minecraft", path); }

    public String label() { return label; }
    public int residents() { return residents; }
    public int houses() { return houses; }
    public Set<BuildingFunction> buildings() { return buildings; }
    public int guards() { return guards; }
    public int foodDays() { return foodDays; }
    public int radius() { return radius; }
    public int maxResidents() { return maxResidents; }
    public Map<Key, Integer> supplies() { return supplies; }

    public SettlementTier next() {
        return this == CAPITAL ? CAPITAL : values()[ordinal() + 1];
    }

    public SettlementTier previous() {
        return this == CAMP ? CAMP : values()[ordinal() - 1];
    }

    public static List<SettlementTier> ladder() { return List.of(values()); }
}
