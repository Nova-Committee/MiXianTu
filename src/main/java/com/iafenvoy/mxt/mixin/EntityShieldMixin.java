package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.shield.ShieldService;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityShieldMixin {
    @Inject(method = "setPosRaw", at = @At("HEAD"), cancellable = true)
    private void mxt$guardPosition(double x, double y, double z, CallbackInfo ci) {
        if (ShieldService.blocked((Entity) (Object) this, x, y, z)) ci.cancel();
    }
}
