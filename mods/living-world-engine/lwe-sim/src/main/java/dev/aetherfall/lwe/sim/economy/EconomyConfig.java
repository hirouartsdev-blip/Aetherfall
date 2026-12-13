package dev.aetherfall.lwe.sim.economy;

/**
 * Ritmos da economia de comida, por hora de trabalho de um NPC.
 *
 * @param plotsPerFarmerHour    canteiros que um agricultor planta ou colhe por hora
 * @param plotsPerResident      tamanho de lavoura que o assentamento quer por morador
 * @param plotsClearedPerHour   canteiros novos que um agricultor abre por hora (arar, cercar)
 * @param penSpacesPerHerdHour  lugares de cercado que um criador constrói por hora
 * @param penTarget             lugares de cercado que o assentamento quer por tipo de animal
 * @param captureChance         chance por hora de trabalho de um criador trazer um animal selvagem
 * @param cookBatchesPerHour    receitas que um cozinheiro faz por hora
 * @param reserveDays           dias de comida que o assentamento tenta manter guardados
 * @param feedReserve           quanto de cada ração os cozinheiros não usam (fica para os animais)
 * @param rawTarget             base da meta de comida silvestre (×4) quando a reserva está baixa
 * @param craftBatchesPerHour   receitas de material (tábuas, portas...) que um artesão faz por hora
 * @param stepsPerBuilderHour   blocos que um construtor coloca por hora de jogo
 * @param carryPerBuilderHour   itens que um construtor leva do estoque ao canteiro por hora
 */
public record EconomyConfig(float plotsPerFarmerHour, int plotsPerResident, float plotsClearedPerHour,
                            float penSpacesPerHerdHour, int penTarget, float captureChance,
                            float cookBatchesPerHour, int reserveDays, int feedReserve, int rawTarget,
                            float craftBatchesPerHour, float stepsPerBuilderHour, int carryPerBuilderHour) {
    public static final EconomyConfig DEFAULT = new EconomyConfig(8f, 3, 1f, 0.5f, 10, 0.15f, 4f, 20, 8, 64, 12f, 25f, 256);
}
