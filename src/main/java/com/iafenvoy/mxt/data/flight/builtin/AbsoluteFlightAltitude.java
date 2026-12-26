package com.iafenvoy.mxt.data.flight.builtin;

import com.iafenvoy.mxt.data.flight.FlightAltitude;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.DoubleSupplier;

public record AbsoluteFlightAltitude(double y) implements FlightAltitude {
    public static final MapCodec<AbsoluteFlightAltitude> CODEC = Codec.doubleRange(-20_000_000, 20_000_000).fieldOf("y").xmap(AbsoluteFlightAltitude::new, AbsoluteFlightAltitude::y);

    @Override
    public MapCodec<AbsoluteFlightAltitude> codec() {
        return CODEC;
    }

    @Override
    public double ceiling(ServerPlayer player, double takeoffY, DoubleSupplier naturalSurface) {
        return this.y;
    }
}
