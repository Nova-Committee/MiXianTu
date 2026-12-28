package com.iafenvoy.mxt.data.flight.builtin;

import com.iafenvoy.mxt.data.flight.FlightAltitude;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.world.entity.LivingEntity;

import java.util.function.DoubleSupplier;

public record SurfaceFlightAltitude(double height, FlightAltitude fallback) implements FlightAltitude {
    public static final MapCodec<SurfaceFlightAltitude> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.doubleRange(0, 4096).fieldOf("height").forGetter(SurfaceFlightAltitude::height),
            Codec.lazyInitialized(() -> FlightAltitude.CODEC).optionalFieldOf("fallback", new TakeoffFlightAltitude(24)).forGetter(SurfaceFlightAltitude::fallback)
    ).apply(i, SurfaceFlightAltitude::new));

    @Override
    public MapCodec<SurfaceFlightAltitude> codec() {
        return CODEC;
    }

    @Override
    public double ceiling(LivingEntity entity, double takeoffY, DoubleSupplier naturalSurface) {
        double ground = naturalSurface.getAsDouble();
        return Double.isFinite(ground) ? ground + this.height : this.fallback.ceiling(entity, takeoffY, naturalSurface);
    }
}
