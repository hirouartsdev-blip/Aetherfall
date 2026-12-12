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
 * @param rawTarget             quanto de cada material bruto (tronco, pedra, areia...) os coletores tentam manter guardado
 */
public record EconomyConfig(float plotsPerFarmerHour, int plotsPerResident, float plotsClearedPerHour,
                            float penSpacesPerHerdHour, int penTarget, float captureChance,
                            float cookBatchesPerHour, int reserveDays, int feedReserve, int rawTarget) {
    public static final EconomyConfig DEFAULT = new EconomyConfig(8f, 3, 1f, 0.5f, 10, 0.15f, 4f, 20, 8, 64);
}
