package dev.aetherfall.lwe.sim.combat;

import java.util.ArrayList;
import java.util.List;

/**
 * Portão na luta (pedido do dono): os guardas esperam atrás do portão fechado; sem portão, ou com ele aberto ou
 * quebrado, fazem parede de escudos na abertura. Os inimigos batem no portão até quebrar (o Ogro bate mais forte); os
 * Goblins não batem, procuram outra entrada. Só regras, sem Minecraft.
 */
public final class GateTactics {
    public enum State { OPEN, CLOSED, BROKEN }

    /** Vida de cada bloco do portão (golpes de força 1). */
    public static final int HP_PER_BLOCK = 6;

    private GateTactics() {}

    /** Estado pelos blocos: metade ou mais faltando, quebrado; algum aberto, aberto; senão, fechado. */
    public static State state(int total, int missing, int open) {
        if (total <= 0 || missing * 2 >= total) return State.BROKEN;
        return open > 0 ? State.OPEN : State.CLOSED;
    }

    /** Vida do portão inteiro. */
    public static int hp(int blocks) {
        return Math.max(1, blocks) * HP_PER_BLOCK;
    }

    /** Força de um golpe no portão: Ogro 4, machado 2, o resto 1. */
    public static int hitPower(boolean ogre, boolean axe) {
        return ogre ? 4 : axe ? 2 : 1;
    }

    /** O Goblin não bate em portão: procura outra entrada (ou espera de longe provocando). */
    public static boolean breaksGates(CombatStyle style) {
        return style != CombatStyle.SWARM;
    }

    /**
     * Lugar de cada defensor, no sistema do portão: {@code along} ao longo do portão (0 = meio), {@code depth} para fora
     * (negativo = dentro da vila).
     */
    public record Post(double along, double depth) {}

    /**
     * Lugares dos defensores de corpo a corpo.
     * <ul>
     *   <li>Portão fechado: duas fileiras atrás dele (2 e 3,5 blocos para dentro), um pouco mais largas que o portão.</li>
     *   <li>Aberto, quebrado ou abertura sem portão: parede de escudos na abertura (fila no vão), o resto logo atrás.</li>
     * </ul>
     */
    public static List<Post> posts(State s, int width, int n) {
        List<Post> out = new ArrayList<>();
        boolean closed = s == State.CLOSED;
        int perRow = Math.max(1, closed ? width + 2 : width);
        double[] rows = closed ? new double[] {-2, -3.5, -5} : new double[] {0, -1.5, -3};
        for (int i = 0; i < n; i++) {
            int row = Math.min(rows.length - 1, i / perRow), col = i % perRow;
            double along = (col - (perRow - 1) / 2.0) * (closed ? 1.2 : 1.0);
            out.add(new Post(along, rows[row]));
        }
        return out;
    }

    /** Está do lado de fora do portão ({@code depth} positivo, no sistema do portão). */
    public static boolean outside(double depth) {
        return depth > 0.5;
    }
}
