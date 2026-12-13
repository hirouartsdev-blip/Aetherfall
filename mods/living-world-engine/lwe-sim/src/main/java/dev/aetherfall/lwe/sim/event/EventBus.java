package dev.aetherfall.lwe.sim.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Barramento síncrono de eventos de domínio. Os módulos publicam fatos ("Persona morreu",
 * "memória mudou") sem conhecer quem escuta, o que evita dependências circulares.
 *
 * <p>Eventos publicados durante a entrega de outro evento entram numa fila e são entregues
 * depois, em ordem, sem recursão. Um ouvinte com erro não impede os demais.
 */
public final class EventBus {
    private static final Logger LOG = LoggerFactory.getLogger("LivingWorld/EventBus");
    private final List<Listener<?>> listeners = new ArrayList<>();
    private final ArrayDeque<DomainEvent> queue = new ArrayDeque<>();
    private boolean dispatching;
    private long delivered;
    private long failures;

    public <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> handler) {
        listeners.add(new Listener<>(type, handler));
    }

    public void publish(DomainEvent event) {
        queue.add(event);
        if (dispatching) return;
        dispatching = true;
        try {
            DomainEvent next;
            while ((next = queue.poll()) != null) {
                for (Listener<?> l : List.copyOf(listeners)) {
                    l.offer(next);
                }
            }
        } finally {
            dispatching = false;
        }
    }

    public long delivered() {
        return delivered;
    }

    public long failures() {
        return failures;
    }

    private final class Listener<E extends DomainEvent> {
        final Class<E> type;
        final Consumer<? super E> handler;

        Listener(Class<E> type, Consumer<? super E> handler) {
            this.type = type;
            this.handler = handler;
        }

        void offer(DomainEvent event) {
            if (!type.isInstance(event)) return;
            try {
                handler.accept(type.cast(event));
                delivered++;
            } catch (RuntimeException ex) {
                failures++;
                LOG.error("Ouvinte de {} falhou", type.getSimpleName(), ex);
            }
        }
    }
}
