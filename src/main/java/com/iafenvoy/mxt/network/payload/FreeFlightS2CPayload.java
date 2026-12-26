package com.iafenvoy.mxt.network.payload;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.runtime.flight.FreeFlightMotion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

public record FreeFlightS2CPayload(FreeFlightMotion motion) implements CustomPacketPayload {
    public static final Type<FreeFlightS2CPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "free_flight"));
    public static final StreamCodec<FriendlyByteBuf, FreeFlightS2CPayload> STREAM_CODEC = FreeFlightMotion.STREAM_CODEC.map(FreeFlightS2CPayload::new, FreeFlightS2CPayload::motion);

    @Override
    public @NonNull Type<FreeFlightS2CPayload> type() {
        return TYPE;
    }
}
