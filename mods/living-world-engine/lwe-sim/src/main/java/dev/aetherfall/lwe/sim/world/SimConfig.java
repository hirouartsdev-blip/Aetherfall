package dev.aetherfall.lwe.sim.world;

/**
 * Parâmetros ajustáveis da simulação (o mod preenche a partir do arquivo de configuração do servidor).
 *
 * @param maxPersonas            limite de Personas vivas no servidor
 * @param memoryCapacity         lembranças por Persona
 * @param rumorsPerPersona       boatos que cada Persona consegue guardar
 * @param retellRetention        quanto da fidelidade sobra a cada vez que um boato é recontado
 * @param minRetellFidelity      abaixo disso o boato é vago demais para ser recontado
 * @param maxTalksPerDay         conversas por dia da Persona mais sociável
 * @param courierCargo           boatos que um mensageiro ou comerciante leva por viagem
 * @param courierAudience        quantos moradores ouvem as notícias quando ele chega
 */
public record SimConfig(int maxPersonas, int memoryCapacity, int rumorsPerPersona, float retellRetention,
                        float minRetellFidelity, int maxTalksPerDay, int courierCargo, int courierAudience) {
    public static final SimConfig DEFAULT = new SimConfig(2000, 32, 16, 0.8f, 0.15f, 4, 8, 4);
}
