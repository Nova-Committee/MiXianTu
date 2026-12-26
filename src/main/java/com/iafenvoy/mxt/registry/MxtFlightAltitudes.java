package com.iafenvoy.mxt.registry;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.flight.FlightAltitude;
import com.iafenvoy.mxt.data.flight.builtin.AbsoluteFlightAltitude;
import com.iafenvoy.mxt.data.flight.builtin.SurfaceFlightAltitude;
import com.iafenvoy.mxt.data.flight.builtin.TakeoffFlightAltitude;
import com.iafenvoy.mxt.data.flight.builtin.UnlimitedFlightAltitude;
import com.mojang.serialization.MapCodec;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MxtFlightAltitudes {
    public static final DeferredRegister<MapCodec<? extends FlightAltitude>> REGISTRY = DeferredRegister.create(MxtRegistries.FLIGHT_ALTITUDE_TYPE, MiXianTu.MOD_ID);

    static {
        REGISTRY.register("surface", () -> SurfaceFlightAltitude.CODEC);
        REGISTRY.register("absolute", () -> AbsoluteFlightAltitude.CODEC);
        REGISTRY.register("takeoff", () -> TakeoffFlightAltitude.CODEC);
        REGISTRY.register("unlimited", () -> UnlimitedFlightAltitude.CODEC);
    }

    private MxtFlightAltitudes() {
    }
}
