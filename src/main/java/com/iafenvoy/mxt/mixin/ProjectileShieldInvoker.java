package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.api.ShieldProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.EventHooks;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Projectile.class)
public abstract class ProjectileShieldInvoker implements ShieldProjectile {
    @Shadow
    protected abstract ProjectileDeflection hitTargetOrDeflectSelf(HitResult hitResult);

    @Override
    public @Nullable Entity mxt$shieldOwner() {
        return ((Projectile) (Object) this).getOwner();
    }

    @Override
    public void mxt$onShieldImpact(EntityHitResult hit) {
        Projectile projectile = (Projectile) (Object) this;
        if (!EventHooks.onProjectileImpact(projectile, hit) && !projectile.isRemoved())
            this.hitTargetOrDeflectSelf(hit);
    }
}
