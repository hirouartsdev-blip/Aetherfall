package dev.aetherfall.lwe.sim.build;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.aetherfall.lwe.sim.id.Key;

import java.util.List;

/**
 * Uma construção que as sociedades sabem erguer, lida dos datapacks
 * ({@code data/<ns>/livingworld/buildings/<nome>.json}).
 *
 * @param id        identificador
 * @param function  para que serve
 * @param template  estrutura em blocos ({@code minecraft:village/plains/houses/plains_small_house_1})
 * @param builders  espécies que constroem este prédio (vazio = qualquer uma)
 * @param priority  desempate entre prédios da mesma função (maior = preferido)
 * @param extraBlocks blocos acrescentados à estrutura original (ex.: uma cama na casa do pescador), por
 *                  cima do que estiver naquela posição; o arquivo da estrutura não é alterado
 * @param asIs      usar a estrutura exatamente como o mod dela a fez (sem trocar madeira nem acrescentar blocos):
 *                  obrigatório para estruturas de mods com licença "todos os direitos reservados" ou "sem derivados"
 * @param wood      madeira fixa desta construção (tronco, ex.: {@code minecraft:dark_oak_log} para os Pillagers),
 *                  no lugar da madeira da região
 * @param minTier   nível mínimo da vila para erguer esta construção (vazio = desde o acampamento). Ex.: as tendas
 *                  de lã e osso dos Goblins só numa Vila, depois que o comerciante trouxer o material
 * @param site      onde fica: lote aplainado da vila ou escavada numa encosta/caverna perto dela
 */
public record BuildingDef(Key id, BuildingFunction function, Key template, List<Key> builders, int priority,
                          List<ExtraBlock> extraBlocks, boolean asIs, java.util.Optional<Key> wood,
                          java.util.Optional<dev.aetherfall.lwe.sim.settlement.SettlementTier> minTier, BuildingSite site) {
    public BuildingDef(Key id, BuildingFunction function, Key template, List<Key> builders, int priority,
                       List<ExtraBlock> extraBlocks, boolean asIs, java.util.Optional<Key> wood,
                       java.util.Optional<dev.aetherfall.lwe.sim.settlement.SettlementTier> minTier) {
        this(id, function, template, builders, priority, extraBlocks, asIs, wood, minTier, BuildingSite.SURFACE);
    }

    /** Um bloco a mais: posição na estrutura e o estado no formato de comando ({@code minecraft:red_bed[facing=east,part=foot]}). */
    public record ExtraBlock(List<Integer> pos, String state) {
        public static final Codec<ExtraBlock> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.listOf(3, 3).fieldOf("pos").forGetter(ExtraBlock::pos),
                Codec.STRING.fieldOf("state").forGetter(ExtraBlock::state)
        ).apply(i, ExtraBlock::new));
    }

    public BuildingDef(Key id, BuildingFunction function, Key template, List<Key> builders, int priority) {
        this(id, function, template, builders, priority, List.of());
    }

    public BuildingDef(Key id, BuildingFunction function, Key template, List<Key> builders, int priority,
                       List<ExtraBlock> extraBlocks) {
        this(id, function, template, builders, priority, extraBlocks, false, java.util.Optional.empty(), java.util.Optional.empty());
    }

    public BuildingDef(Key id, BuildingFunction function, Key template, List<Key> builders, int priority,
                       List<ExtraBlock> extraBlocks, boolean asIs, java.util.Optional<Key> wood) {
        this(id, function, template, builders, priority, extraBlocks, asIs, wood, java.util.Optional.empty());
    }

    public static final Codec<BuildingDef> CODEC = RecordCodecBuilder.create(i -> i.group(
            Key.CODEC.fieldOf("id").forGetter(BuildingDef::id),
            BuildingFunction.CODEC.fieldOf("function").forGetter(BuildingDef::function),
            Key.CODEC.fieldOf("template").forGetter(BuildingDef::template),
            Key.CODEC.listOf().optionalFieldOf("builders", List.of()).forGetter(BuildingDef::builders),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(BuildingDef::priority),
            ExtraBlock.CODEC.listOf().optionalFieldOf("extra_blocks", List.of()).forGetter(BuildingDef::extraBlocks),
            Codec.BOOL.optionalFieldOf("as_is", false).forGetter(BuildingDef::asIs),
            Key.CODEC.optionalFieldOf("wood").forGetter(BuildingDef::wood),
            dev.aetherfall.lwe.sim.settlement.SettlementTier.CODEC.optionalFieldOf("min_tier").forGetter(BuildingDef::minTier),
            BuildingSite.CODEC.optionalFieldOf("site", BuildingSite.SURFACE).forGetter(BuildingDef::site)
    ).apply(i, BuildingDef::new));

    public boolean builtBy(Key species) {
        return builders.isEmpty() || builders.contains(species);
    }

    /** A vila já tem o nível que esta construção pede. */
    public boolean allowedAt(dev.aetherfall.lwe.sim.settlement.SettlementTier tier) {
        return minTier.isEmpty() || tier.ordinal() >= minTier.get().ordinal();
    }
}
