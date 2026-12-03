package com.iafenvoy.mxt.compat.ysm;

import com.iafenvoy.mxt.api.MountVehicle;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

public final class YsmMountPose {
    private YsmMountPose() {
    }

    public static @Nullable Entity seatedVehicle(@Nullable Entity vehicle) {
        return vehicle instanceof MountVehicle && !vehicle.shouldRiderSit() ? null : vehicle;
    }
}
