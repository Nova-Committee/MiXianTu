package com.iafenvoy.mxt.network.payload;

import com.iafenvoy.mxt.MiXianTu;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

import java.util.UUID;

public record ShieldAttackC2SPayload(UUID field) implements CustomPacketPayload {
    public static final Type<ShieldAttackC2SPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "shield_attack"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShieldAttackC2SPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, ShieldAttackC2SPayload::field,
            ShieldAttackC2SPayload::new);

    @Override
    public @NonNull Type<ShieldAttackC2SPayload> type() {
        return TYPE;
    }
}
