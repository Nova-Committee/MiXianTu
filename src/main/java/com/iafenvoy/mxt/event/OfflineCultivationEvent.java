package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.attachment.CultivationAttachment.AdvanceStamp;
import com.iafenvoy.mxt.runtime.cultivation.Cultivator;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Server-thread hooks. Use cultivator.playerId() for identity across phases.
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
     * Cancel to skip one normal offline tick, including shared aura allocation.
     */
    public static final class BeforeTick extends OfflineCultivationEvent implements ICancellableEvent {
        public final UUID sessionId;

        public BeforeTick(Cultivator cultivator, UUID sessionId) {
            super(cultivator);
            this.sessionId = sessionId;
        }
    }

    /**
     * Cancel to hold the original snapshot until an explicit retry. The cultivator is the live player.
     */
    public static final class BeforeResume extends OfflineCultivationEvent implements ICancellableEvent {
        public final UUID sessionId;
        public final Optional<AdvanceStamp> lastApplied;

        public BeforeResume(Cultivator cultivator, UUID sessionId, Optional<AdvanceStamp> lastApplied) {
            super(cultivator);
            this.sessionId = sessionId;
            this.lastApplied = lastApplied;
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
