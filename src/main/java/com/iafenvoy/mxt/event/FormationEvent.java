package com.iafenvoy.mxt.event;

import com.iafenvoy.mxt.data.formation.FormationIntervals;
import com.iafenvoy.mxt.runtime.formation.FormationInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

import java.util.Optional;

/**
 * Lifecycle hooks for world-backed formation instances. The active configuration is read from
 * {@link FormationInstance#formation()}; no identifier is duplicated on the event.
 */
public abstract class FormationEvent extends Event {
    private final ServerLevel level;
    private final BlockPos controller;
    private final FormationInstance instance;

    protected FormationEvent(ServerLevel level, BlockPos controller, FormationInstance instance) {
        this.level = level;
        this.controller = controller;
        this.instance = instance.copy();
    }

    public ServerLevel getLevel() {
        return this.level;
    }

    public BlockPos getController() {
        return this.controller;
    }

    /**
     * Returns a detached snapshot of the state at publication.
     */
    public FormationInstance getInstance() {
        return this.instance.copy();
    }

    /**
     * Checks the definition without allocating a second instance snapshot.
     */
    public boolean is(Identifier id) {
        return this.instance.formation().equals(id);
    }

    public long activatedAt() {
        return this.instance.activatedAt();
    }

    public long ageTicks() {
        return Math.max(0L, this.level.getGameTime() - this.activatedAt());
    }

    /**
     * On TickEffects, matches the first module beat at or after each activation-relative interval.
     */
    public boolean due(Identifier id, int intervalTicks) {
        int beat = FormationIntervals.TICK;
        return intervalTicks >= beat && this.is(id) && this.ageTicks() >= intervalTicks && this.ageTicks() % intervalTicks < beat;
    }

    /**
     * Payment and insertion are complete. The opening action follows this notification.
     */
    public static final class Activated extends FormationEvent {
        public Activated(ServerLevel level, BlockPos pos, FormationInstance instance) {
            super(level, pos, instance);
        }
    }

    /**
     * Delivered directly to matching subscriptions on the server thread.
     */
    public static final class Pulse extends FormationEvent {
        private final long time;

        public Pulse(ServerLevel level, BlockPos pos, FormationInstance instance, long time) {
            super(level, pos, instance);
            this.time = time;
        }

        @Override
        public long ageTicks() {
            return Math.max(0L, this.time - this.activatedAt());
        }

        @Override
        public boolean due(Identifier id, int intervalTicks) {
            return this.is(id) && intervalTicks > 0 && this.ageTicks() > 0 && this.ageTicks() % intervalTicks == 0;
        }
    }

    public static final class Activate extends FormationEvent implements ICancellableEvent {
        public Activate(ServerLevel level, BlockPos pos, FormationInstance instance) {
            super(level, pos, instance);
        }
    }

    public enum EndReason {
        STOPPED, EXPIRED, STRUCTURE_CHANGED, UPKEEP_FAILED, MISSING_DEFINITION
    }

    public static final class Deactivate extends FormationEvent {
        private final EndReason reason;

        public Deactivate(ServerLevel level, BlockPos pos, FormationInstance instance) {
            this(level, pos, instance, EndReason.STOPPED);
        }

        public Deactivate(ServerLevel level, BlockPos pos, FormationInstance instance, EndReason reason) {
            super(level, pos, instance);
            this.reason = reason;
        }

        public EndReason getReason() {
            return this.reason;
        }
    }

    /**
     * One settled period, posted once the formation's upkeep for it has been charged. Deliberately not cancellable:
     * the resource is already spent, so cancelling would drain the payer while suppressing every effect. Anything
     * that wants to suppress the work belongs on {@link TickEffects}. A period is 20 ticks, and it is posted only on
     * the beat that starts one, not on every module beat inside it.
     */
    public static final class Tick extends FormationEvent {
        public Tick(ServerLevel level, BlockPos pos, FormationInstance instance) {
            super(level, pos, instance);
        }
    }

    /**
     * The part of a beat a listener may suppress: {@code tick_action} and the per-entity enter/tick/exit actions.
     * Posted on every module beat (one per 10 ticks), so a listener holding a formation frozen cancels all of them.
     * Upkeep for the period is already charged and is not refunded; to stop the formation, take it down.
     */
    public static final class TickEffects extends FormationEvent implements ICancellableEvent {
        public TickEffects(ServerLevel level, BlockPos pos, FormationInstance instance) {
            super(level, pos, instance);
        }
    }

    /**
     * Upkeep for this period could not be paid: no payer could be resolved, or the payer is short of a resource.
     * Cancelling keeps the formation registered and lets the period pass without paying; the remaining beats of that
     * period still run, because this hook is about surviving a lean stretch rather than about freezing the array.
     */
    public static final class UpkeepFailed extends FormationEvent implements ICancellableEvent {
        private final Optional<Entity> payer;
        private final Optional<Identifier> failedResource;

        public UpkeepFailed(ServerLevel level, BlockPos pos, FormationInstance instance, Optional<Entity> payer, Optional<Identifier> failedResource) {
            super(level, pos, instance);
            this.payer = payer;
            this.failedResource = failedResource;
        }

        // Empty when the owner is missing: offline, dead, or never recorded.
        public Optional<Entity> getPayer() {
            return this.payer;
        }

        // Empty when there was nobody to pay at all.
        public Optional<Identifier> getFailedResource() {
            return this.failedResource;
        }
    }
}
