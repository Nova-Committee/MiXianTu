package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.flight.FreeFlightMotion;
import com.iafenvoy.mxt.runtime.flight.FreeFlightPermission;
import com.iafenvoy.mxt.runtime.flight.FreeFlightPrediction;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class FreeFlightPlayerMixin {
    @Inject(method = "getFlyingSpeed", at = @At("HEAD"), cancellable = true)
    private void mxt$freeFlightAcceleration(CallbackInfoReturnable<Float> callback) {
        Player player = (Player) (Object) this;
        if (!player.level().isClientSide()) return;
        FreeFlightMotion motion = FreeFlightPrediction.motion(player);
        if (motion != FreeFlightMotion.INACTIVE)
            callback.setReturnValue((float) (motion.horizontalLimit(player.isSprinting()) * (1 - 0.91F) / 0.98F));
    }

    @ModifyExpressionValue(method = "causeFallDamage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;mayFly()Z"))
    private boolean mxt$freeFlightFallDamage(boolean allowed) {
        Player player = (Player) (Object) this;
        return allowed && (!FreeFlightPermission.owns(player) || player.getAbilities().flying || FreeFlightPermission.external(player));
    }
}
