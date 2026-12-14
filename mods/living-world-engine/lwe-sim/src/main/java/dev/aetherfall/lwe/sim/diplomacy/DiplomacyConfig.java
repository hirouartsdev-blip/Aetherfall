package dev.aetherfall.lwe.sim.diplomacy;

/**
 * Regras da diplomacia (seção 4). O dono não quer guerra toda hora: o padrão é {@code intensity = 1} (rara).
 *
 * @param intensity       0 = nunca há guerra sozinha, 1 = rara (padrão), 2 = normal, 3 = frequente
 * @param minPeaceDays    dias mínimos de paz entre duas guerras do mesmo par de povos
 * @param warTension      tensão (0–100) a partir da qual um povo com queixa pensa em declarar guerra (com intensidade 1)
 * @param truceWeariness  cansaço (0–100) que faz um lado pedir trégua
 * @param maxWarDays      a guerra não passa disto sem trégua (os dois lados cansam)
 * @param truceDays       dias de trégua antes de negociar
 * @param talkDays        dias de negociação até a paz
 * @param allianceScore   relação (0–100) para dois povos em paz virarem aliados
 * @param conquest        vila vencida sem defensores muda de dono (em vez de só ser saqueada)
 */
public record DiplomacyConfig(int intensity, int minPeaceDays, float warTension, float truceWeariness, int maxWarDays,
                              int truceDays, int talkDays, float allianceScore, boolean conquest) {
    public static final DiplomacyConfig DEFAULT = new DiplomacyConfig(1, 10, 60f, 60f, 12, 3, 2, 60f, true);

    public DiplomacyConfig(int intensity, int minPeaceDays, float warTension, float truceWeariness, int maxWarDays,
                           int truceDays, int talkDays, float allianceScore) {
        this(intensity, minPeaceDays, warTension, truceWeariness, maxWarDays, truceDays, talkDays, allianceScore, true);
    }

    /** Multiplicador da vontade de guerrear: 0, 1, 2 ou 3. */
    public float factor() {
        return Math.max(0, Math.min(3, intensity));
    }
}
