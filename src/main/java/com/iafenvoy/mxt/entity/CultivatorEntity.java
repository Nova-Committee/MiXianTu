package com.iafenvoy.mxt.entity;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtEntityDataSerializers;
import com.iafenvoy.mxt.runtime.npc.NpcInteractions;
import com.iafenvoy.mxt.runtime.npc.NpcService;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

public final class CultivatorEntity extends PathfinderMob {
    private static final EntityDataAccessor<NpcAppearance> APPEARANCE = SynchedEntityData.defineId(
            CultivatorEntity.class, MxtEntityDataSerializers.NPC_APPEARANCE.get());
    private boolean wasSeated;

    public CultivatorEntity(EntityType<? extends CultivatorEntity> type, Level level) {
        super(type, level);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.28D).add(Attributes.ATTACK_DAMAGE, 2.0D);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 7.0F));
        this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NonNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(APPEARANCE, NpcAppearance.DEFAULT);
    }

    public NpcAppearance appearance() {
        return this.entityData.get(APPEARANCE);
    }

    public void setAppearance(NpcAppearance appearance) {
        if (!this.level().isClientSide()) this.entityData.set(APPEARANCE, appearance);
    }

    public boolean isSeatedCultivating() {
        return this.isAlive() && !this.isPassenger() && !this.isVisuallySwimming()
                && this.getExistingData(MxtAttachments.CULTIVATION).map(CultivationAttachment::cultivating).orElse(false);
    }

    @Override
    public void travel(@NonNull Vec3 input) {
        super.travel(this.isSeatedCultivating() ? new Vec3(0.0D, input.y(), 0.0D) : input);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (this.level() instanceof ServerLevel level) NpcService.initializeAfterSpawn(level, this);
    }

    @Override
    public void tick() {
        // Worldgen may add the entity before its chunk is visible to entity lookups.
        if (this.tickCount == 1 && this.level() instanceof ServerLevel level) {
            NpcService.initializeAfterSpawn(level, this);
            if (this.isRemoved()) return;
        }
        super.tick();
        boolean seated = this.isSeatedCultivating();
        if (this.wasSeated == seated) return;
        this.wasSeated = seated;
        this.refreshDimensions();
    }

    @Override
    protected @NonNull InteractionResult mobInteract(@NonNull Player player, @NonNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty())
            return super.mobInteract(player, hand);
        if (player instanceof ServerPlayer serverPlayer && !NpcInteractions.greet(serverPlayer, this))
            return super.mobInteract(player, hand);
        return InteractionResult.SUCCESS;
    }
}
