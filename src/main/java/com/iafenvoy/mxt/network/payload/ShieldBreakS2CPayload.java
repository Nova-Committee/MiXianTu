package com.iafenvoy.mxt.network.payload;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

public record ShieldBreakS2CPayload(Holder<EnergyShield> shield, Vec3 center) implements CustomPacketPayload {
    public static final Type<ShieldBreakS2CPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "shield_break"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ShieldBreakS2CPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.holderRegistry(MxtResourceKeys.ENERGY_SHIELD), ShieldBreakS2CPayload::shield,
            Vec3.STREAM_CODEC, ShieldBreakS2CPayload::center, ShieldBreakS2CPayload::new);

    @Override
    public @NonNull Type<ShieldBreakS2CPayload> type() {
        return TYPE;
    }
}
