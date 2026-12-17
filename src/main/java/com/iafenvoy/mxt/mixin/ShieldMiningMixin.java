package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.shield.ShieldPrediction;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ShieldMiningMixin {
    // Held mining fires the same input event as a fresh attack every tick.
    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void mxt$stopMiningThroughShield(boolean down, CallbackInfo ci) {
        Minecraft mc = (Minecraft) (Object) this;
        if (down && mc.gameMode != null && ShieldPrediction.blocksMining(mc)) {
            mc.gameMode.stopDestroyBlock();
            ci.cancel();
        }
    }
}
