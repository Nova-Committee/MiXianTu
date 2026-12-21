package com.iafenvoy.mxt.network.payload;

import com.iafenvoy.mxt.MiXianTu;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import java.util.UUID;

public record ShieldContactC2SPayload(UUID field, Vec3 motion) implements CustomPacketPayload {
    public static final Type<ShieldContactC2SPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "shield_contact"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShieldContactC2SPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ShieldContactC2SPayload::field,
            Vec3.STREAM_CODEC, ShieldContactC2SPayload::motion,
            ShieldContactC2SPayload::new);

    @Override
    public @NonNull Type<ShieldContactC2SPayload> type() {
        return TYPE;
    }
}
