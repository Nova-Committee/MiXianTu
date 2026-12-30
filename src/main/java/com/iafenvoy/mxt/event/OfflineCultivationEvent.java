package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.runtime.cultivation.Cultivator;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Server-thread hooks. Use cultivator.playerId() for identity across all three phases.
 */
public abstract class OfflineCultivationEvent extends Event {
    public final Cultivator cultivator;

    private OfflineCultivationEvent(Cultivator cultivator) {
        this.cultivator = cultivator;
    }

    /**
     * Snapshot player-only inputs here. Cancel to exclude a method that requires an online player.
     */
    public static final class Capture extends OfflineCultivationEvent implements ICancellableEvent {
        public Capture(Cultivator cultivator) {
            super(cultivator);
        }
    }

    /**
     * Restore custom attachments on the detached calculation entity, including after a restart.
     */
    public static final class Restore extends OfflineCultivationEvent {
        public Restore(Cultivator cultivator) {
            super(cultivator);
        }
    }

    /**
     * Apply explicitly deferred player operations on login. Keep writes idempotent across save retries.
     */
    public static final class Resume extends OfflineCultivationEvent {
        public Resume(Cultivator cultivator) {
            super(cultivator);
        }
    }
}
