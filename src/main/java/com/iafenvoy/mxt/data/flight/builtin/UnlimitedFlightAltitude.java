package com.iafenvoy.mxt.data.flight.builtin;

import com.iafenvoy.mxt.data.flight.FlightAltitude;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.entity.LivingEntity;

import java.util.function.DoubleSupplier;

public enum UnlimitedFlightAltitude implements FlightAltitude {
    INSTANCE;
    public static final MapCodec<UnlimitedFlightAltitude> CODEC = MapCodec.unit(INSTANCE);

    @Override
    public MapCodec<UnlimitedFlightAltitude> codec() {
        return CODEC;
    }

    @Override
    public double ceiling(LivingEntity entity, double takeoffY, DoubleSupplier naturalSurface) {
        return Double.POSITIVE_INFINITY;
    }
}
