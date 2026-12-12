package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.id.Key;

import java.util.Map;
import java.util.Set;

/**
 * O que a simulação sabe de uma construção: tamanho, quantos blocos (passos de obra), lista de
 * materiais e o que ela dá pronta (camas, estações, espaço de estoque).
 *
 * @param missing materiais sem caminho a partir do que a aldeia coleta (vazio: construível)
 */
public record BuildingPlan(BuildingDef def, int sizeX, int sizeY, int sizeZ, int steps, Map<Key, Integer> materials,
                           Set<Key> stations, int beds, int storage, Set<Key> missing) {
    public BuildingPlan {
        materials = Map.copyOf(materials);
        stations = Set.copyOf(stations);
        missing = Set.copyOf(missing);
    }

    public Key id() { return def.id(); }

    public boolean buildable() { return missing.isEmpty(); }

    public int totalItems() {
        return materials.values().stream().mapToInt(Integer::intValue).sum();
    }
}
