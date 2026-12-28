package com.iafenvoy.mxt.data.flight.builtin;

import com.iafenvoy.mxt.data.flight.FlightAltitude;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.entity.LivingEntity;

import java.util.function.DoubleSupplier;

public record TakeoffFlightAltitude(double height) implements FlightAltitude {
    public static final MapCodec<TakeoffFlightAltitude> CODEC = Codec.doubleRange(0, 4096).fieldOf("height").xmap(TakeoffFlightAltitude::new, TakeoffFlightAltitude::height);

    @Override
    public MapCodec<TakeoffFlightAltitude> codec() {
        return CODEC;
    }

    @Override
    public double ceiling(LivingEntity entity, double takeoffY, DoubleSupplier naturalSurface) {
        return takeoffY + this.height;
    }
}
