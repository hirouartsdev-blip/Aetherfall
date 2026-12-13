package dev.aetherfall.lwe.sim.guard;

import java.util.List;
import java.util.UUID;

/**
 * Regras dos guardas, sem Minecraft (testáveis): por onde cada um ronda, quem atende a um pedido de socorro e
 * quando recua para se curar.
 *
 * <p><b>Ronda.</b> Os guardas andam por um anel de {@link #POINTS} pontos em volta do centro (a 75% do raio da vila),
 * todos no mesmo sentido e espaçados por igual: com 2 guardas, um fica sempre do lado oposto ao outro. A cada
 * {@link #STEP_TICKS} ticks cada um passa para o próximo ponto. O caminho é o mesmo no corpo e na conta, e não
 * depende de sorteio: dois guardas nunca se amontoam no mesmo ponto.
 */
public final class GuardDuty {
    /** Pontos no anel da ronda. */
    public static final int POINTS = 8;
    /** Tempo em cada trecho da ronda (15 s). */
    public static final long STEP_TICKS = 300;
    /** Distância do anel ao centro, em fração do raio da vila. */
    public static final double RING = 0.75;
    /** Alcance do pedido de socorro: um morador atacado chama os guardas até esta distância (blocos). */
    public static final double ALARM_RANGE = 32;
    /** Quantos guardas atendem a um mesmo pedido de socorro (os mais perto); os outros continuam a ronda. */
    public static final int RESPONDERS = 2;
    /** Com menos vida que isto (fração), o guarda recua da luta para se curar. */
    public static final float RETREAT_BELOW = 0.25f;
    /** Volta à luta quando já sarou até aqui (fração). */
    public static final float RETURN_ABOVE = 0.6f;

    private GuardDuty() {}

    /** Posição do guarda na lista de guardas da vila (ordenada pelo id, igual em todo lugar); -1 se não está nela. */
    public static int indexOf(UUID guard, List<UUID> guards) {
        List<UUID> sorted = guards.stream().sorted().toList();
        return sorted.indexOf(guard);
    }

    /** Ponto do anel (0 a POINTS-1) onde o guarda {@code index} de {@code count} deve estar em {@code gameTime}. */
    public static int patrolPoint(int index, int count, long gameTime) {
        if (count <= 0 || index < 0) return 0;
        int offset = (int) Math.round((double) index * POINTS / count);
        long step = Math.floorDiv(gameTime, STEP_TICKS);
        return (int) Math.floorMod(step + offset, POINTS);
    }

    /** Posição (x, z) do ponto {@code point} do anel em volta de ({@code cx}, {@code cz}). */
    public static double[] pointXZ(double cx, double cz, double radius, int point) {
        double a = 2 * Math.PI * point / POINTS;
        double r = Math.max(4, radius * RING);
        return new double[] {cx + Math.cos(a) * r, cz + Math.sin(a) * r};
    }

    /**
     * Quem atende ao socorro: os {@link #RESPONDERS} guardas livres mais perto, dentro de {@link #ALARM_RANGE}.
     *
     * @param distancesSqr distância ao quadrado de cada guarda até o morador atacado
     * @param busy         guarda já lutando ou recuando (não conta)
     * @return índices (na mesma ordem das listas) dos guardas que vão
     */
    public static List<Integer> responders(double[] distancesSqr, boolean[] busy) {
        java.util.List<Integer> free = new java.util.ArrayList<>();
        for (int i = 0; i < distancesSqr.length; i++) {
            if (!busy[i] && distancesSqr[i] <= ALARM_RANGE * ALARM_RANGE) free.add(i);
        }
        free.sort(java.util.Comparator.comparingDouble(i -> distancesSqr[i]));
        return List.copyOf(free.subList(0, Math.min(RESPONDERS, free.size())));
    }

    /**
     * Recuar ou não, com folga para não ficar indo e voltando: quem está recuando só volta com {@link #RETURN_ABOVE}
     * de vida; quem está lutando só recua abaixo de {@link #RETREAT_BELOW}. Se não há para onde ir (sem aliados por
     * perto e o inimigo é mais rápido), quem chama decide continuar lutando.
     */
    public static boolean retreating(boolean wasRetreating, float healthFraction) {
        return wasRetreating ? healthFraction < RETURN_ABOVE : healthFraction < RETREAT_BELOW;
    }
}
