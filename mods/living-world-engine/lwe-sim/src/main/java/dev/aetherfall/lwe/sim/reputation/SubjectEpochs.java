package dev.aetherfall.lwe.sim.reputation;

import dev.aetherfall.lwe.sim.memory.Subject;

import java.util.HashMap;
import java.util.Map;

/** Contador de mudanças por sujeito: aumenta quando qualquer opinião sobre ele pode ter mudado. */
public final class SubjectEpochs {
    private final Map<Subject, Long> epochs = new HashMap<>();
    private long global;

    public void bump(Subject s) {
        epochs.merge(s, 1L, Long::sum);
    }

    /** Invalida tudo (por exemplo, quando uma Persona morre e sai de todas as médias). */
    public void bumpAll() {
        global++;
    }

    public long of(Subject s) {
        return epochs.getOrDefault(s, 0L) + global * 1_000_000_007L;
    }
}
