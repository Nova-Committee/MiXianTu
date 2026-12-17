package com.iafenvoy.mxt.entity;

import com.iafenvoy.mxt.api.AuraHandler;
import com.iafenvoy.mxt.api.ShieldProjectile;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.particle.SpiritWispParticleOptions;
import com.iafenvoy.mxt.registry.MxtCapabilities;
import com.iafenvoy.mxt.registry.MxtEntityDataSerializers;
import com.iafenvoy.mxt.registry.MxtEntityTypes;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.mxt.runtime.spirit.AuraHandlerUtil;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.util.DefinitionText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.Optional;

/**
 * Server-authoritative projectile carrying a specific aura and amount.
 */
public final class SpiritBurstEntity extends ThrowableProjectile {
    private static final int MAX_LIFETIME_TICKS = 100;
    private static final double PARTICLE_SPACING = 0.16D;
    private static final float TRAIL_PARTICLE_SIZE = 0.085F;
    private static final EntityDataAccessor<Double> AMOUNT = SynchedEntityData.defineId(SpiritBurstEntity.class, MxtEntityDataSerializers.DOUBLE.get());
    private static final EntityDataAccessor<Integer> PARTICLE_COLOR = SynchedEntityData.defineId(SpiritBurstEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<Holder<Aura>>> AURA = SynchedEntityData.defineId(SpiritBurstEntity.class, MxtEntityDataSerializers.AURA.get());

    public SpiritBurstEntity(EntityType<? extends SpiritBurstEntity> type, Level level) {
        super(type, level);
    }

    public SpiritBurstEntity(Level level, LivingEntity owner, Holder<Aura> aura, double amount, int particleColor) {
        this(MxtEntityTypes.SPIRIT_BURST.get(), level);
        this.setOwner(owner);
        this.setAura(aura);
        this.setAmount(amount);
        this.setParticleColor(particleColor);
        this.setPos(owner.getX(), owner.getEyeY() - 0.1D, owner.getZ());
        this.shootFromRotation(owner, owner.getXRot(), owner.getYRot(), 0.0F, 1.25F, 0.0F);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NonNull Builder builder) {
        builder.define(AMOUNT, 0.0D);
        builder.define(PARTICLE_COLOR, 0xFFFFFF);
        builder.define(AURA, Optional.empty());
    }

    @Override
    public void tick() {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.ENTITY)) {
            if (!this.level().isClientSide() && this.tryHitAuraHandler()) return;
            super.tick();
            if (this.level().isClientSide()) this.spawnTrailParticles();
            else if (this.tickCount >= MAX_LIFETIME_TICKS) this.discard();
        }
    }

    @Override
    protected boolean canHitEntity(@NonNull Entity entity) {
        return false;
    }

    @Override
    protected void onHitBlock(@NonNull BlockHitResult hit) {
        if (this.level() instanceof ServerLevel level) {
            this.fill(MxtCapabilities.findBlock(level, hit.getBlockPos(), hit.getDirection(), this.ownerLivingEntity()));
            this.discard();
        }
    }

    @Override
    protected double getDefaultGravity() {
        return 0.0D;
    }

    @Override
    protected void readAdditionalSaveData(@NonNull ValueInput input) {
        this.setAmount(input.getDoubleOr("amount", 0.0D));
        this.setParticleColor(input.getIntOr("particle_color", 0xFFFFFF));
        input.read("aura", Aura.CODEC).ifPresent(this::setAura);
    }

    @Override
    protected void addAdditionalSaveData(@NonNull ValueOutput output) {
        output.putDouble("amount", this.getAmount());
        output.putInt("particle_color", this.getParticleColor());
        this.getAura().ifPresent(aura -> output.store("aura", Aura.CODEC, aura));
    }

    @Override
    public boolean hurtServer(@NonNull ServerLevel level, @NonNull DamageSource source, float amount) {
        return false;
    }

    public double getAmount() {
        return this.getEntityData().get(AMOUNT);
    }

    public void setAmount(double amount) {
        this.getEntityData().set(AMOUNT, AuraHandlerUtil.requireNonNegative(amount));
    }

    public int getParticleColor() {
        return this.getEntityData().get(PARTICLE_COLOR);
    }

    public void setParticleColor(int particleColor) {
        // A definition authors its tint through vanilla's string colour codec, which carries an alpha byte the trail
        // never uses - it draws with its own fade - so only the RGB part is kept rather than the whole value refused.
        this.getEntityData().set(PARTICLE_COLOR, particleColor & 0xFFFFFF);
    }

    public void setAura(@NotNull Holder<Aura> aura) {
        this.getEntityData().set(AURA, Optional.of(aura));
    }

    private Optional<Holder<Aura>> getAura() {
        return this.getEntityData().get(AURA);
    }

    private void spawnTrailParticles() {
        Vec3 current = this.position();
        Vec3 previous = new Vec3(this.xo, this.yo, this.zo);
        Vec3 movement = current.subtract(previous);
        int samples = Math.max(1, (int) Math.ceil(movement.length() / PARTICLE_SPACING));
        // The first sample is the previous tick's last one; skipping it avoids regularly spaced bright clumps.
        for (int index = 1; index <= samples; index++) {
            Vec3 point = previous.lerp(current, (double) index / samples);
            int color = this.variedParticleColor();
            this.level().addParticle(new SpiritWispParticleOptions(color, TRAIL_PARTICLE_SIZE), point.x, point.y, point.z,
                    0.0D, 0.0D, 0.0D);
        }
    }

    private int variedParticleColor() {
        int color = this.getParticleColor();
        float red = (color >> 16 & 0xFF) / 255.0F;
        float green = (color >> 8 & 0xFF) / 255.0F;
        float blue = (color & 0xFF) / 255.0F;
        if (0.2126F * red + 0.7152F * green + 0.0722F * blue < 0.1F) {
            red = Math.min(1.0F, red + this.random.nextFloat() * 0.125F);
            green = Math.min(1.0F, green + this.random.nextFloat() * 0.125F);
            blue = Math.min(1.0F, blue + this.random.nextFloat() * 0.125F);
        }
        return ((int) (red * 255.0F) << 16) | ((int) (green * 255.0F) << 8) | (int) (blue * 255.0F);
    }

    // The whole cell the block stands in plus the one above it: a display stand shows its item 1.65 above a shape
    // that stops at 1.4375, so a shape-based hit flies over the stand and pours into nothing.
    private static final double SPIRIT_REACH_HEIGHT = 2.0D;

    // Vanilla ray casts only test the block cell currently crossed, and a container is reached as a place
    // rather than as its collision shape; a regular block hit still wins when it is closer.
    private boolean tryHitAuraHandler() {
        if (!(this.level() instanceof ServerLevel level)) return false;
        Vec3 start = this.position();
        Vec3 end = start.add(this.getDeltaMovement());
        double closestDistance = Double.POSITIVE_INFINITY;
        AuraHandler closestHandler = null;
        Vec3 intake = start;
        LivingEntity owner = this.ownerLivingEntity();

        BlockPos min = BlockPos.containing(Math.min(start.x, end.x) - 1.0D, Math.min(start.y, end.y) - 1.0D, Math.min(start.z, end.z) - 1.0D);
        BlockPos max = BlockPos.containing(Math.max(start.x, end.x) + 1.0D, Math.max(start.y, end.y) + 1.0D, Math.max(start.z, end.z) + 1.0D);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            AABB reach = new AABB(pos).expandTowards(0.0D, SPIRIT_REACH_HEIGHT - 1.0D, 0.0D);
            // AABB.clip only detects entry, so a burst starting within reach is already there.
            Vec3 reached = reach.contains(start) ? start : reach.clip(start, end).orElse(null);
            if (reached == null) continue;

            double distance = start.distanceToSqr(reached);
            if (distance < closestDistance) {
                AuraHandler handler = MxtCapabilities.findBlock(level, pos, null, owner);
                if (handler == null) continue;
                closestDistance = distance;
                closestHandler = handler;
                intake = reached;
            }
        }

        if (closestHandler == null) return false;

        BlockHitResult blockHit = this.level().clip(new ClipContext(start, end, Block.COLLIDER, Fluid.NONE, this));
        if (blockHit.getType() != BlockHitResult.Type.MISS
                && (blockHit.isInside() || start.distanceToSqr(blockHit.getLocation()) <= closestDistance))
            return false;

        if (ShieldProjectile.intercept(this, intake)) return true;
        this.fill(closestHandler);
        this.discard();
        return true;
    }

    private void fill(@Nullable AuraHandler handler) {
        if (handler == null || this.getAmount() <= 0.0D) return;
        this.getAura().ifPresent(aura -> {
            double inserted = AuraHandlerUtil.insert(handler, aura, this.getAmount(), false, false, null);
            if (inserted == 0.0D && this.getOwner() instanceof ServerPlayer player)
                player.sendSystemMessage(Component.translatable("actionbar.mxt.spirit_burst.target_refused",
                        DefinitionText.nameOrId(aura.value().resource())), true);
        });
    }

    private @Nullable LivingEntity ownerLivingEntity() {
        return this.getOwner() instanceof LivingEntity living ? living : null;
    }
}
