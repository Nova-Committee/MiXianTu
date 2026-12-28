package com.iafenvoy.mxt.data.flight;

import com.iafenvoy.mxt.registry.MxtRegistries;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.world.entity.LivingEntity;

import java.util.function.DoubleSupplier;
import java.util.function.Function;

public interface FlightAltitude {
    Codec<FlightAltitude> CODEC = MxtRegistries.FLIGHT_ALTITUDE_TYPE.byNameCodec().dispatch(FlightAltitude::codec, Function.identity());

    MapCodec<? extends FlightAltitude> codec();

    double ceiling(LivingEntity entity, double takeoffY, DoubleSupplier naturalSurface);
}
