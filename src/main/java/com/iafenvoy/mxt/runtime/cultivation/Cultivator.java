package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;
import java.util.UUID;

/**
 * Event-scoped view. Only namespaced entries in state survive a change of host.
 */
public final class Cultivator {
    private final UUID playerId;
    private final LivingEntity entity;
    private final CompoundTag state;

    Cultivator(ServerPlayer player, CompoundTag state) {
        this(player.getUUID(), player, state);
    }

    Cultivator(OfflineCultivatorEntity body, CompoundTag state) {
        this(body.playerId(), body, state);
    }

    private Cultivator(UUID playerId, LivingEntity entity, CompoundTag state) {
        this.playerId = playerId;
        this.entity = entity;
        this.state = state;
    }

    public UUID playerId() {
        return this.playerId;
    }

    public LivingEntity entity() {
        return this.entity;
    }

    public Optional<ServerPlayer> player() {
        return this.entity instanceof ServerPlayer player ? Optional.of(player) : Optional.empty();
    }

    public CultivationAttachment cultivation() {
        return this.entity.getData(MxtAttachments.CULTIVATION);
    }

    public ResourceHolderAttachment resources() {
        return this.entity.getData(SaturnAttachments.RESOURCE_HOLDER);
    }

    public CompoundTag state() {
        return this.state;
    }
}
