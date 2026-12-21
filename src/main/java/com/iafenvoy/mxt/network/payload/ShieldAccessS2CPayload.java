package com.iafenvoy.mxt.network.payload;

import com.iafenvoy.mxt.MiXianTu;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public record ShieldAccessS2CPayload(Map<UUID, Byte> permissions) implements CustomPacketPayload {
    public static final Type<ShieldAccessS2CPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "shield_access"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShieldAccessS2CPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.map(HashMap::new, UUIDUtil.STREAM_CODEC, ByteBufCodecs.BYTE), ShieldAccessS2CPayload::permissions,
            ShieldAccessS2CPayload::new);

    @Override
    public @NonNull Type<ShieldAccessS2CPayload> type() {
        return TYPE;
    }
}
