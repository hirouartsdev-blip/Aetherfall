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
 * @param livable    passos até a casa servir de moradia: paredes, piso, telhado, portas e camas vêm antes dos
 *                   enfeites; com esses passos feitos os moradores já dormem nela (0 = só quando terminar)
 */
public record BuildingPlan(BuildingDef def, int sizeX, int sizeY, int sizeZ, int steps, Map<Key, Integer> materials,
                           Set<Key> stations, int beds, int storage, Set<Key> missing, int livable) {
    public BuildingPlan(BuildingDef def, int sizeX, int sizeY, int sizeZ, int steps, Map<Key, Integer> materials,
                        Set<Key> stations, int beds, int storage, Set<Key> missing) {
        this(def, sizeX, sizeY, sizeZ, steps, materials, stations, beds, storage, missing, 0);
    }

    public BuildingPlan {
        materials = Map.copyOf(materials);
        stations = Set.copyOf(stations);
        missing = Set.copyOf(missing);
    }

    public Key id() { return def.id(); }

    /** A obra já dá para morar (ou serve para a sua função): paredes, piso, telhado, portas e camas prontos. */
    public boolean usable(Building b) {
        return b.stage() == Building.Stage.DONE || (livable > 0 && b.done() >= livable);
    }

    /** Pode ser construída só com o que a aldeia sabe obter. */
    public boolean buildable() { return missing.isEmpty(); }
}
