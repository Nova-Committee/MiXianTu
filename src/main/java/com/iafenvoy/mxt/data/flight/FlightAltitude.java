package com.iafenvoy.mxt.data.flight;

import com.iafenvoy.mxt.registry.MxtRegistries;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.DoubleSupplier;

public interface FlightAltitude {
    Codec<FlightAltitude> CODEC = MxtRegistries.FLIGHT_ALTITUDE_TYPE.byNameCodec().dispatch(FlightAltitude::codec, codec -> codec);

    MapCodec<? extends FlightAltitude> codec();

    double ceiling(ServerPlayer player, double takeoffY, DoubleSupplier naturalSurface);
}
