package dev.aetherfall.lwe.sim.persona;

/**
 * Situação no momento da decisão.
 *
 * @param factionOrdersHostility a facção ou a civilização mandou tratar o sujeito como inimigo
 * @param factionProtectsSubject a facção declarou o sujeito protegido ou aliado
 * @param injured                a Persona está ferida
 * @param alliesNearby           há aliados por perto (para avisar ou para criar coragem)
 * @param threatLevel            0..1, quão perigoso o sujeito parece agora (armado, maior…)
 */
public record AttitudeContext(boolean factionOrdersHostility, boolean factionProtectsSubject, boolean injured,
                              boolean alliesNearby, float threatLevel) {
    public static final AttitudeContext CALM = new AttitudeContext(false, false, false, false, 0f);
}
