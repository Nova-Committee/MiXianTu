package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.runtime.cultivation.Cultivator;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Read-only check before a simulated tick. Cancel when a decision is required. Also fires during previews.
 */
public final class CultivationAdvanceEvent extends Event implements ICancellableEvent {
    private final Cultivator cultivator;
    private final long logicalTick;

    public CultivationAdvanceEvent(Cultivator cultivator, long logicalTick) {
        this.cultivator = cultivator;
        this.logicalTick = logicalTick;
    }

    public Cultivator getCultivator() {
        return this.cultivator;
    }

    public long getLogicalTick() {
        return this.logicalTick;
    }
}
