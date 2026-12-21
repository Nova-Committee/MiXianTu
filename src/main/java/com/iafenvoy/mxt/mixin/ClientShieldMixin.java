package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.shield.ShieldPrediction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class ClientShieldMixin {
    @Unique
    private Entity mxt$self() {
        return (Entity) (Object) this;
    }

    @Inject(method = "collide", at = @At("RETURN"), cancellable = true)
    private void mxt$clipShieldMotion(Vec3 movement, CallbackInfoReturnable<Vec3> cir) {
        if (this.mxt$self() instanceof Player player && player.isLocalPlayer() && player.level().isClientSide()) {
            Vec3 motion = cir.getReturnValue();
            Vec3 clipped = ShieldPrediction.clip(player, motion);
            if (clipped != motion) cir.setReturnValue(clipped);
        }
    }
}
