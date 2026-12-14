package dev.aetherfall.lwe.sim.threat;

import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Uma família de fera grande (dragão, troll, ciclope...): o que ela faz quando ataca uma vila longe dos jogadores.
 * Os números são o padrão do mod; a frequência geral é ajustada pela configuração ({@link ThreatConfig}).
 *
 * @param power       força de ataque contra a defesa da vila (a força de um guarda comum é ~1)
 * @param range       até quantos blocos do covil a fera ataca vilas
 * @param chancePerDay chance de ataque por dia a uma vila bem perto do covil (cai com a distância)
 * @param lethality   quanto mata quando vence (moradores por ponto de força que sobra)
 * @param burns       queima construções (as que precisam ser consertadas depois)
 * @param livestock   quantos animais do cercado leva por ataque (no máximo)
 * @param foodShare   fração da comida do estoque que se perde (queimada ou roubada)
 * @param trophies    o que fica para a vila quando ela mata a fera (itens do Ice and Fire; sem o mod, nada)
 */
public record BeastKind(String family, float power, int range, float chancePerDay, float lethality, boolean burns,
                        int livestock, float foodShare, Map<Key, Integer> trophies, String name) {

    private static Key iaf(String path) { return Key.of("iceandfire", path); }

    public static final BeastKind DRAGON = new BeastKind("dragon", 14f, 192, 0.035f, 0.6f, true, 3, 0.25f,
            Map.of(iaf("dragonbone"), 12, iaf("fire_dragon_blood"), 1), "dragão");
    public static final BeastKind TROLL = new BeastKind("troll", 4f, 64, 0.04f, 0.5f, false, 1, 0.15f,
            Map.of(iaf("troll_tusk"), 1, iaf("troll_leather_forest"), 2), "troll");
    public static final BeastKind CYCLOPS = new BeastKind("cyclops", 6f, 96, 0.03f, 0.5f, false, 4, 0.05f,
            Map.of(iaf("cyclops_eye"), 1), "ciclope");
    public static final BeastKind HYDRA = new BeastKind("hydra", 8f, 72, 0.02f, 0.7f, false, 2, 0.05f,
            Map.of(iaf("hydra_fang"), 3, iaf("hydra_heart"), 1), "hidra");
    public static final BeastKind GORGON = new BeastKind("gorgon", 5f, 48, 0.01f, 0.8f, false, 0, 0f,
            Map.of(iaf("gorgon_head"), 1), "górgona");
    public static final BeastKind DREAD = new BeastKind("dread", 7f, 128, 0.015f, 0.6f, false, 0, 0.1f,
            Map.of(iaf("dread_shard"), 4), "mortos-vivos do Dread");
    public static final BeastKind SEA_SERPENT = new BeastKind("sea_serpent", 6f, 64, 0.015f, 0.4f, false, 0, 0.1f,
            Map.of(iaf("sea_serpent_scales_blue"), 6), "serpente marinha");
    public static final BeastKind SIREN = new BeastKind("siren", 3f, 64, 0.01f, 0.6f, false, 0, 0f,
            Map.of(iaf("siren_tear"), 1), "sereia");

    public static final List<BeastKind> ALL = List.of(DRAGON, TROLL, CYCLOPS, HYDRA, GORGON, DREAD, SEA_SERPENT, SIREN);

    public static Optional<BeastKind> of(String family) {
        for (BeastKind k : ALL) if (k.family.equals(family)) return Optional.of(k);
        return Optional.empty();
    }
}
