package dev.aetherfall.lwe.sim.combat;

import java.util.ArrayList;
import java.util.List;

/**
 * Formações de um grupo de 3 ou mais lutadores, e onde cada um fica (sem Minecraft: testável).
 *
 * <p>As posições são relativas a um ponto ({@code anchor}) e a uma direção de frente ({@code facing}, em radianos, no
 * plano: 0 = +X, π/2 = +Z). Cada posição diz também para onde aquele lutador olha.
 *
 * <ul>
 *   <li>{@link #LINE} — parede de escudos: escudos lado a lado na frente, quem luta sem escudo logo atrás, besteiros
 *       mais atrás, nos vãos entre os escudos (atiram por cima e pelos lados).</li>
 *   <li>{@link #RING} — roda: todos de costas para dentro, olhando para fora; besteiros no meio.</li>
 *   <li>{@link #WEDGE} — cunha/cerco: o grupo se espalha em volta do inimigo (o ponto é o próprio inimigo); besteiros
 *       ficam a meia distância, atrás dos seus.</li>
 *   <li>{@link #RETREAT} — recuo em ordem: uma parede de frente para o inimigo, andando para trás; feridos na
 *       última fila.</li>
 *   <li>{@link #TESTUDO} — tartaruga: roda apertada, escudos para fora, que anda até o inimigo debaixo de flechas;
 *       quem não tem escudo vai no meio.</li>
 * </ul>
 */
public enum Formation {
    NONE, LINE, RING, WEDGE, RETREAT, TESTUDO;

    /** Papel de cada um dentro da formação. */
    public enum Role { SHIELD, MELEE, RANGED, WOUNDED }

    /** Posição (relativa ao ponto) e direção do olhar. */
    public record Slot(double dx, double dz, double face, Role role) {
        public double dist(double x, double z) {
            return Math.hypot(dx - x, dz - z);
        }
    }

    /** Espaço entre dois lutadores lado a lado (blocos). */
    public static final double SPACING = 1.35;
    /** Distância da fila de trás (blocos). */
    public static final double ROW = 1.6;

    /**
     * Posições para os papéis dados, na mesma ordem de {@code roles}: a posição {@code i} é do lutador {@code i}
     * (use {@link #assign} antes para cada um pegar a mais perto).
     */
    public List<Slot> slots(List<Role> roles, double facing) {
        List<Slot> out = new ArrayList<>();
        switch (this) {
            case NONE -> roles.forEach(r -> out.add(new Slot(0, 0, facing, r)));
            case LINE, RETREAT -> line(roles, facing, out);
            case RING -> ring(roles, facing, out, false);
            case TESTUDO -> ring(roles, facing, out, true);
            case WEDGE -> wedge(roles, facing, out);
        }
        return out;
    }

    private static void line(List<Role> roles, double facing, List<Slot> out) {
        // Fila da frente: escudos (se não há escudos, quem luta de perto); fila 2: corpo a corpo sem escudo e feridos;
        // fila 3: besteiros, nos vãos.
        long shields = roles.stream().filter(r -> r == Role.SHIELD).count();
        Role front = shields > 0 ? Role.SHIELD : Role.MELEE;
        int nFront = (int) roles.stream().filter(r -> r == front).count();
        int nSecond = (int) roles.stream().filter(r -> r != front && (r == Role.MELEE || r == Role.SHIELD || r == Role.WOUNDED)).count();
        int nBack = (int) roles.stream().filter(r -> r == Role.RANGED).count();
        int iFront = 0, iSecond = 0, iBack = 0;
        double fx = Math.cos(facing), fz = Math.sin(facing);   // para a frente
        double sx = -fz, sz = fx;                              // para o lado
        for (Role r : roles) {
            double across, back;
            if (r == front) {
                across = (iFront++ - (nFront - 1) / 2.0) * SPACING;
                back = 0;
            } else if (r == Role.RANGED) {
                // Nos vãos entre os da frente (meio espaço de lado), duas filas atrás.
                // Mesma paridade que a fila da frente: cairia bem atrás de um escudo; desloca meio espaço.
                across = (iBack++ - (nBack - 1) / 2.0) * SPACING + ((nBack - nFront) % 2 == 0 ? SPACING / 2 : 0);
                back = ROW * 2;
            } else {
                across = (iSecond++ - (nSecond - 1) / 2.0) * SPACING;
                back = r == Role.WOUNDED ? ROW * 2.5 : ROW;
            }
            out.add(new Slot(sx * across - fx * back, sz * across - fz * back, facing, r));
        }
    }

    private static void ring(List<Role> roles, double facing, List<Slot> out, boolean tight) {
        // Tartaruga: só os escudos ficam na borda; o resto (sem escudo, atirador, ferido) vai no meio.
        java.util.function.Predicate<Role> inside = tight ? r -> r != Role.SHIELD : r -> r == Role.RANGED || r == Role.WOUNDED;
        int outer = (int) roles.stream().filter(inside.negate()).count();
        int inner = roles.size() - outer;
        // Raio para caber todo mundo de ombro a ombro, nunca menor que 2 (senão se esbarram); a tartaruga aperta mais.
        double radius = Math.max(tight ? 1.6 : 2.0, outer * (tight ? 1.05 : SPACING) / (2 * Math.PI));
        int io = 0, ii = 0;
        for (Role r : roles) {
            if (inside.test(r)) {
                double a = facing + 2 * Math.PI * ii++ / Math.max(1, inner);
                double rr = inner <= 1 ? 0 : Math.min(1.0, radius - 1.2);
                out.add(new Slot(Math.cos(a) * rr, Math.sin(a) * rr, a, r));
            } else {
                double a = facing + 2 * Math.PI * io++ / Math.max(1, outer);
                out.add(new Slot(Math.cos(a) * radius, Math.sin(a) * radius, a, r)); // olha para fora
            }
        }
    }

    private static void wedge(List<Role> roles, double facing, List<Slot> out) {
        // O ponto é o inimigo; "facing" aponta do grupo para o inimigo. Os de perto fecham um arco em volta dele,
        // começando pelo nosso lado e abrindo para os flancos (cerco); com 5 ou mais, fecha a volta inteira.
        int melee = (int) roles.stream().filter(r -> r != Role.RANGED).count();
        int ranged = roles.size() - melee;
        double arc = melee >= 5 ? 2 * Math.PI : Math.min(2 * Math.PI, melee * Math.PI / 3);
        double from = facing + Math.PI;    // o nosso lado do inimigo
        int im = 0, ir = 0;
        for (Role r : roles) {
            if (r == Role.RANGED) {
                double a = from + (ir++ - (ranged - 1) / 2.0) * 0.35;
                out.add(new Slot(Math.cos(a) * 8, Math.sin(a) * 8, a + Math.PI, r));
            } else {
                double t = melee == 1 ? 0 : (melee >= 5 ? (double) im / melee : im / (double) (melee - 1) - 0.5);
                im++;
                double a = from + arc * t;
                out.add(new Slot(Math.cos(a) * 2.0, Math.sin(a) * 2.0, a + Math.PI, r)); // olha para o inimigo
            }
        }
    }

    /**
     * Quem vai para qual posição, para ninguém atravessar a formação: cada posição, por ordem, pega o lutador livre
     * do mesmo papel mais perto dela (se não sobra ninguém do papel, qualquer um). Devolve, para cada lutador, o
     * índice da posição dele.
     *
     * @param xs posição de cada lutador, relativa ao ponto da formação
     */
    public static int[] assign(List<Slot> slots, double[] xs, double[] zs, List<Role> roles) {
        int n = roles.size();
        int[] out = new int[n];
        java.util.Arrays.fill(out, -1);
        boolean[] taken = new boolean[n];
        for (int s = 0; s < slots.size() && s < n; s++) {
            Slot slot = slots.get(s);
            int best = -1;
            double bestD = Double.MAX_VALUE;
            for (int pass = 0; pass < 2 && best < 0; pass++)
                for (int i = 0; i < n; i++) {
                    if (taken[i] || pass == 0 && roles.get(i) != slot.role()) continue;
                    double d = slot.dist(xs[i], zs[i]);
                    if (d < bestD) {
                        bestD = d;
                        best = i;
                    }
                }
            if (best >= 0) {
                taken[best] = true;
                out[best] = s;
            }
        }
        return out;
    }
}
