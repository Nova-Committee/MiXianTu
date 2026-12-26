package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.flight.FreeFlightMotion;
import com.iafenvoy.mxt.runtime.flight.FreeFlightPrediction;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(LocalPlayer.class)
public abstract class FreeFlightLocalPlayerMixin {
    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Abilities;getFlyingSpeed()F"))
    private float mxt$freeFlightVerticalAcceleration(float original) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        FreeFlightMotion motion = FreeFlightPrediction.motion(player);
        if (motion == FreeFlightMotion.INACTIVE) return original;
        double speed = player.input.keyPresses.shift() ? motion.descent() : motion.ascentLimit(player.getY());
        return (float) (speed * (1 - 0.6) / 3);
    }

    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, name = "delta")
    private Vec3 mxt$freeFlightMovement(Vec3 delta, MoverType moverType) {
        if (moverType != MoverType.SELF) return delta;
        LocalPlayer player = (LocalPlayer) (Object) this;
        FreeFlightMotion motion = FreeFlightPrediction.motion(player);
        if (motion == FreeFlightMotion.INACTIVE || FreeFlightPrediction.hasImpulse(player)) return delta;
        Input keys = player.input.keyPresses;
        boolean idle = !keys.forward() && !keys.backward() && !keys.left() && !keys.right() && !keys.jump() && !keys.shift();
        return motion.constrain(delta, player.getY(), player.isSprinting(), idle);
    }
}
