package dev.aetherfall.lwe.sim.combat;

/**
 * Relógio da formação de um grupo: decide quando trocar, com as esperas de {@link Tactics#keep}, e lembra da última
 * formação de verdade. Se a formação se desfaz por um instante (terreno ruim por 3 segundos, inimigo fora de vista),
 * ao voltar o grupo retoma a mesma formação sem zerar a conta e sem o líder gritar a ordem de novo. Antes, cada
 * desfeita zerava a espera e os besteiros no morro trocavam entre roda e linha a cada 2 a 5 segundos.
 */
public final class FormationClock {
    /** Até quanto tempo depois de desfeita (ticks) a formação anterior ainda vale para a espera. */
    public static final int RESUME_TICKS = 100;

    private Formation shape = Formation.NONE;
    private long since;
    private Formation held = Formation.NONE;
    private long heldSince, lastActive = Long.MIN_VALUE / 2;

    /** Resultado de um passo: a formação agora e se é uma ordem nova (para o líder gritar). */
    public record Step(Formation shape, boolean changed) {}

    public Step step(Formation wanted, long now) {
        Formation cur = shape;
        long from = since;
        boolean resuming = false;
        if (cur == Formation.NONE && held != Formation.NONE && now - lastActive < RESUME_TICKS) {
            cur = held;
            from = heldSince;
            resuming = true;
        }
        Formation next = Tactics.keep(cur, wanted, (int) Math.min(Integer.MAX_VALUE, now - from));
        boolean changed = next != cur;
        if (changed) since = now;
        else if (resuming) since = from;
        shape = next;
        if (next != Formation.NONE) {
            if (changed || held != next) heldSince = since;
            held = next;
            lastActive = now;
        }
        return new Step(next, changed && next != Formation.NONE);
    }

    /** Desfaz agora (sem inimigo, terreno ruim), lembrando da formação para a espera. */
    public void drop() {
        shape = Formation.NONE;
    }

    /** A formação atual, ou a de pouco antes se ela se desfez há menos de {@link #RESUME_TICKS}. */
    public Formation recent(long now) {
        if (shape != Formation.NONE) return shape;
        return now - lastActive < RESUME_TICKS ? held : Formation.NONE;
    }

    public Formation shape() {
        return shape;
    }

    public long since() {
        return since;
    }
}
