package com.iafenvoy.mxt.runtime.formation;

import com.iafenvoy.mxt.data.formation.FormationIntervals;
import com.iafenvoy.mxt.data.formation.FormationIntervals.Origin;
import com.iafenvoy.mxt.event.FormationEvent;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Process-wide subscriptions. Register once during setup or run the returned handle when no longer needed.
 */
public final class FormationEvents {
    private static final Map<Identifier, List<Subscription>> LISTENERS = new ConcurrentHashMap<>();
    static final AtomicLong REVISION = new AtomicLong();

    private FormationEvents() {
    }

    public static Runnable register(Identifier id, int interval, Consumer<FormationEvent.Pulse> callback) {
        return register(id, interval, Origin.ACTIVATION, callback);
    }

    /**
     * Returns an idempotent unsubscribe operation. Changes take effect on the next dispatch.
     */
    public static Runnable register(Identifier id, int interval, Origin origin, Consumer<FormationEvent.Pulse> callback) {
        if (interval < 1 || interval > FormationIntervals.MAX_TICKS)
            throw new IllegalArgumentException("Invalid interval " + interval);
        Subscription listener = new Subscription(interval, Objects.requireNonNull(origin), Objects.requireNonNull(callback));
        LISTENERS.compute(id, (key, old) -> {
            List<Subscription> copy = new ArrayList<>(old == null ? List.of() : old);
            copy.add(listener);
            return List.copyOf(copy);
        });
        REVISION.incrementAndGet();
        return () -> LISTENERS.computeIfPresent(id, (key, old) -> {
            List<Subscription> copy = old.stream().filter(entry -> entry != listener).toList();
            if (copy.size() != old.size()) REVISION.incrementAndGet();
            return copy.isEmpty() ? null : copy;
        });
    }

    static List<Subscription> listeners(Identifier id) {
        return LISTENERS.getOrDefault(id, List.of());
    }

    record Subscription(int interval, Origin origin, Consumer<FormationEvent.Pulse> callback) {
    }
}
