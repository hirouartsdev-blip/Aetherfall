package dev.aetherfall.expeditions;

import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class ExpeditionConfig {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue AUTOMATIC = B.comment("Abre expedicoes automaticamente quando houver jogadores. Somente dungeons de mods; vanilla permanece intacto.").define("automatic", true);
    public static final ModConfigSpec.IntValue INTERVAL_MIN = B.comment("Intervalo real aleatorio entre tentativas de abrir uma expedicao.").defineInRange("intervalMinMinutes",30,1,1440);
    public static final ModConfigSpec.IntValue INTERVAL_MAX = B.defineInRange("intervalMaxMinutes",60,1,1440);
    public static final ModConfigSpec.IntValue DURATION = B.comment("Prazo real, contado somente depois da geracao e verificacao das saidas.").defineInRange("durationMinutes",60,1,1440);
    public static final ModConfigSpec.IntValue MAX_ACTIVE = B.comment("Limite global. Cada expedicao sempre usa exatamente tres portais.").defineInRange("maxActive",1,1,8);
    public static final ModConfigSpec.IntValue BLOCKS_PER_TICK = B.comment("Orcamento de trabalho para inspecao/limpeza. A colocacao nativa usa no maximo um chunk por tick.").defineInRange("blocksPerTick",8192,256,65536);
    public static final ModConfigSpec.IntValue MAX_PIECES = B.defineInRange("maxStructurePieces",1200,1,10000);
    public static final ModConfigSpec.IntValue MAX_WIDTH = B.comment("Estruturas que excederem este limite sao recusadas antes de abrir o portal.").defineInRange("maxStructureWidth",480,32,768);
    public static final ModConfigSpec.IntValue MIN_DISTANCE = B.defineInRange("minimumSpawnDistance",192,64,2048);
    public static final ModConfigSpec.IntValue MAX_DISTANCE = B.defineInRange("maximumSpawnDistance",512,64,4096);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> STRUCTURES = B.comment("Adaptadores iniciais. Adicione somente estruturas previamente testadas no vazio. Nunca use IDs minecraft:.").defineListAllowEmpty("structures",List.of("dungeoncrawl:dungeon","dungeons_arise:bandit_towers"),o->o instanceof String s && s.contains(":") && !s.startsWith("minecraft:"));
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SUPPRESS = B.comment("IDs adicionais de dungeons de mods cuja geracao FUTURA deve ser bloqueada no Overworld. Nao remove estruturas existentes. Deixe vazio ate validar o adaptador correspondente.").defineListAllowEmpty("additionalSuppressedStructures",List.of(),o->o instanceof String s && s.contains(":") && !s.startsWith("minecraft:"));
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> DIFFICULTIES = B.comment("Dificuldades sorteadas: 1 verde, 2 azul, 3 roxo, 4 vermelho.").defineList("difficulties",List.of(1,2,3,4),o->o instanceof Integer n && n>=1 && n<=4);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> MAX_QUALITY = B.comment("Qualidade maxima de raros por dificuldade 1..4. Escala 0 comum, 1 incomum, 2 raro, 3 epico, 4 lendario/mitico, 5 perfeito. Exige exatamente quatro valores; lista invalida usa 1/2/3/5.").defineList("maximumRareQuality",List.of(1,2,3,5),o->o instanceof Integer n&&n>=0&&n<=5);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> RARE_IDS = B.comment("IDs extras sujeitos ao limite GLOBAL de cinco unidades por expedicao.").defineListAllowEmpty("rareItemIds",List.of(),o->o instanceof String);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> RARE_TAGS = B.comment("Tags adicionais, sem #. Essencias Arcana e de Cinzas ficam sempre preservadas.").defineListAllowEmpty("rareItemTags",List.of(),o->o instanceof String);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> RARE_NAMESPACES = B.comment("Mods cujos itens de equipamento sao considerados recompensas raras. Materiais e essencias nao sao classificados por esta regra.").defineListAllowEmpty("rareEquipmentNamespaces",List.of("artifacts","relics","irons_spellbooks","irons_jewelry","artifice","simplyswords","runic_arsenal","cataclysm","iceandfire","aquamirae"),o->o instanceof String);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> RARE_COMPONENTS = B.comment("Componentes que identificam pergaminhos, gemas e equipamento afixado. Usa IDs registrados reais, comparados com os componentes presentes.").defineListAllowEmpty("rareComponents",List.of("irons_spellbooks:spell_container","apotheosis:affixes","apotheosis:gem"),o->o instanceof String);
    public static final ModConfigSpec.BooleanValue CLAIMS_FAIL_CLOSED = B.comment("Se uma integracao de protecao conhecida falhar, nao abre portais automaticos nesse mundo.").define("claimsFailClosed",true);
    public static final ModConfigSpec SPEC=B.build();
    private ExpeditionConfig() {}
}
