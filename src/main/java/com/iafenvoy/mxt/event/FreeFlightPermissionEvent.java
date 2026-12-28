package com.iafenvoy.mxt.event;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/**
 * Cancel on the server game bus to forbid powered free flight at this position.
 */
public final class FreeFlightPermissionEvent extends LivingEvent implements ICancellableEvent {
    private final BlockPos position;

    public FreeFlightPermissionEvent(LivingEntity entity, BlockPos position) {
        super(entity);
        this.position = position.immutable();
    }

    public BlockPos getPosition() {
        return this.position;
    }
}
