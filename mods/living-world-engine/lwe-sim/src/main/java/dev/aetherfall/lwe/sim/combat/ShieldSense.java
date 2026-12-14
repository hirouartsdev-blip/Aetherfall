package dev.aetherfall.lwe.sim.combat;

/**
 * Quando levantar e quando baixar o escudo, como um jogador (sem Minecraft: testável).
 *
 * <p>Levanta quando: um inimigo está mirando nele (besta ou arco carregando, olhando na direção dele); uma flecha ou
 * outro projétil vem na direção dele; ou um inimigo de perto vai bater e ele próprio ainda não pode bater. Baixa para
 * contra-atacar quando pode bater e o alvo está ao alcance, ou quando não há perigo. Machado desliga o escudo por
 * {@link #AXE_DISABLE_TICKS} (regra do Minecraft para o jogador; aqui vale igual para o NPC).
 */
public final class ShieldSense {
    /** Tempo do escudo desligado por um golpe de machado (5 s, como no jogador). */
    public static final int AXE_DISABLE_TICKS = 100;
    /** Até onde um atirador mirando conta como ameaça (blocos). */
    public static final double AIM_RANGE = 32;
    /** Tolerância da mira (graus): o atirador está olhando para ele. */
    public static final double AIM_CONE_DEG = 10;

    private ShieldSense() {}

    /**
     * O atirador está mirando em mim: a direção do olhar dele passa a menos de {@link #AIM_CONE_DEG} graus (ou a
     * menos de 1 bloco de lado, de perto) de mim.
     *
     * @param lx direção do olhar do atirador (não precisa ser unitária)
     * @param dx vetor do atirador até mim
     */
    public static boolean aimedAt(double lx, double ly, double lz, double dx, double dy, double dz) {
        double dl = Math.sqrt(dx * dx + dy * dy + dz * dz), ll = Math.sqrt(lx * lx + ly * ly + lz * lz);
        if (dl < 1e-6 || ll < 1e-6 || dl > AIM_RANGE) return false;
        double cos = (lx * dx + ly * dy + lz * dz) / (dl * ll);
        if (cos <= 0) return false;
        double sin = Math.sqrt(Math.max(0, 1 - cos * cos));
        return cos >= Math.cos(Math.toRadians(AIM_CONE_DEG)) || sin * dl < 1.0;
    }

    /**
     * Um projétil vem em mim: andando em linha reta (aproximação boa para o próximo segundo), passa a menos de
     * {@code radius} blocos de mim, à frente dele e dentro de {@code horizonTicks}.
     *
     * @param px posição do projétil menos a minha
     * @param vx velocidade do projétil (blocos por tick)
     */
    public static boolean incoming(double px, double py, double pz, double vx, double vy, double vz, double radius, int horizonTicks) {
        double vv = vx * vx + vy * vy + vz * vz;
        if (vv < 1e-4) return false;
        double t = -(px * vx + py * vy + pz * vz) / vv;   // instante de maior aproximação
        if (t < 0 || t > horizonTicks) return false;
        double cx = px + vx * t, cy = py + vy * t, cz = pz + vz * t;
        return cx * cx + cy * cy + cz * cz < radius * radius;
    }

    /** O que o corpo enxerga neste tick. */
    public record Sense(boolean aimedAt, boolean projectile, boolean meleeThreatClose, boolean canStrike,
                        boolean targetInReach, boolean disabled) {}

    /**
     * Levantar ({@code true}) ou baixar o escudo.
     *
     * @param defensive estilo disciplinado (Villager): segura o escudo também enquanto espera o inimigo chegar
     */
    public static boolean raise(Sense s, boolean raisedNow, boolean defensive) {
        if (s.disabled()) return false;
        // Flecha vindo ou besta apontada: escudo na hora, mesmo que pudesse bater.
        if (s.projectile() || s.aimedAt()) return true;
        // Contra-ataque: pode bater e o alvo está ao alcance.
        if (s.canStrike() && s.targetInReach()) return false;
        // Inimigo de perto e o golpe dele vem antes do meu.
        if (s.meleeThreatClose()) return true;
        // Esperando o inimigo chegar: o disciplinado segura o escudo; o agressivo baixa para avançar mais rápido.
        return defensive && raisedNow && s.targetInReach();
    }

    /**
     * O escudo cobre um golpe vindo da direção {@code (dx, dz)} (do atacante até mim) para quem olha para
     * {@code (lx, lz)}: a mesma conta do Minecraft (golpe de frente; meia-volta de cobertura).
     */
    public static boolean covers(double lx, double lz, double dx, double dz) {
        // O jogo compara o olhar com a direção de mim até o atacante: tem que estar à frente.
        return lx * -dx + lz * -dz > 0;
    }
}
