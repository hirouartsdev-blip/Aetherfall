package dev.aetherfall.lwe.sim.build;

import dev.aetherfall.lwe.sim.id.Key;

import java.util.Map;
import java.util.Set;

/**
 * Uma construção já analisada: o que a estrutura pede em materiais e o que ela oferece.
 * Montada pelo lado do jogo a partir dos blocos da estrutura.
 *
 * @param def        a definição
 * @param sizeX      largura
 * @param sizeY      altura
 * @param sizeZ      profundidade
 * @param steps      blocos a colocar (cada um é um passo de obra)
 * @param materials  itens necessários (um por bloco; meia laje dupla = 2; cama e porta = 1)
 * @param stations   estações de trabalho dentro dela (bancada, fornalha, panela...)
 * @param beds       camas (vagas de moradia)
 * @param storage    pilhas de armazenamento (baús e barris)
 * @param missing    materiais que nenhuma cadeia de coleta e receita conhecida produz
 */
public record BuildingPlan(BuildingDef def, int sizeX, int sizeY, int sizeZ, int steps, Map<Key, Integer> materials,
                           Set<Key> stations, int beds, int storage, Set<Key> missing) {
    public BuildingPlan {
        materials = Map.copyOf(materials);
        stations = Set.copyOf(stations);
        missing = Set.copyOf(missing);
    }

    public Key id() { return def.id(); }

    /** Pode ser construída só com o que a aldeia sabe obter. */
    public boolean buildable() { return missing.isEmpty(); }
}
