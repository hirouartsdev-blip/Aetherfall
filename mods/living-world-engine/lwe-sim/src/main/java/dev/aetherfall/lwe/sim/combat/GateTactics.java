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

    /** Quanto a fila de dentro fica atrás do portão (blocos): longe o bastante para ninguém se amontoar na portinha. */
    public static final double INSIDE_LINE = 4;
    /** Sem portão construído: a fila fica esta distância do lado de fora da abertura. */
    public static final double OUTSIDE_LINE = 3;

    /**
     * Lugares dos defensores de corpo a corpo (pedido do dono, 2026-12-16: "não pode ser no vão do portão, senão fica tudo
     * agrupadinho e parece que estão bugados").
     * <ul>
     *   <li>Com portão (fechado, aberto ou quebrado): fila de dentro, {@link #INSIDE_LINE} blocos para trás, mais larga
     *   que o vão (quem passar dá de cara com a parede de escudos); a segunda fila 1,5 bloco atrás.</li>
     *   <li>Sem portão construído (só a abertura): fila do lado de fora, {@link #OUTSIDE_LINE} blocos na frente, como
     *   uma barreira.</li>
     * </ul>
     * Nunca no vão.
     */
    public static List<Post> posts(State s, boolean hasGate, int width, int n) {
        List<Post> out = new ArrayList<>();
        int perRow = Math.max(3, width + 4);
        double[] rows = hasGate ? new double[] {-INSIDE_LINE, -INSIDE_LINE - 1.5, -INSIDE_LINE - 3}
                : new double[] {OUTSIDE_LINE, OUTSIDE_LINE + 1.5, OUTSIDE_LINE + 3};
        for (int i = 0; i < n; i++) {
            int row = Math.min(rows.length - 1, i / perRow), col = i % perRow;
            // Do meio para as pontas: 0, +1, -1, +2, -2...
            int k = (col + 1) / 2 * (col % 2 == 1 ? 1 : -1);
            out.add(new Post(k * 1.3, rows[row]));
        }
        return out;
    }

    /** Compatível com quem não sabe se há portão: com portão. */
    public static List<Post> posts(State s, int width, int n) {
        return posts(s, true, width, n);
    }

    /** Está do lado de fora do portão ({@code depth} positivo, no sistema do portão). */
    public static boolean outside(double depth) {
        return depth > 0.5;
    }
}
