package com.iafenvoy.mxt.entity;

import com.iafenvoy.mxt.registry.MxtEntityTypes;
import com.iafenvoy.mxt.runtime.cultivation.OfflineCultivationService;
import com.iafenvoy.mxt.runtime.world.AuraResult;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

public final class OfflineCultivatorEntity extends Avatar {
    private static final EntityDataAccessor<ResolvableProfile> PROFILE = SynchedEntityData.defineId(
            OfflineCultivatorEntity.class, EntityDataSerializers.RESOLVABLE_PROFILE);
    private UUID playerId;
    private @Nullable AuraResult cachedEnvironment;

    public @Nullable AuraResult cachedEnvironment() {
        return this.cachedEnvironment;
    }

    public void setCachedEnvironment(@Nullable AuraResult environment) {
        this.cachedEnvironment = environment;
    }

    public OfflineCultivatorEntity(EntityType<? extends OfflineCultivatorEntity> type, Level level) {
        super(type, level);
        this.setInvulnerable(true);
        this.setNoGravity(true);
        this.noPhysics = true;
    }

    public OfflineCultivatorEntity(ServerLevel level, ResolvableProfile profile) {
        this(MxtEntityTypes.OFFLINE_CULTIVATOR.get(), level);
        this.playerId = profile.partialProfile().id();
        this.entityData.set(PROFILE, profile);
        this.setCustomName(Component.literal(profile.partialProfile().name()));
        this.setCustomNameVisible(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NonNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(PROFILE, Mannequin.DEFAULT_PROFILE);
    }

    @Override
    public @NonNull ResolvableProfile getProfile() {
        return this.entityData.get(PROFILE);
    }

    public UUID playerId() {
        return this.playerId;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel level && !OfflineCultivationService.report(level, this)) this.discard();
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
