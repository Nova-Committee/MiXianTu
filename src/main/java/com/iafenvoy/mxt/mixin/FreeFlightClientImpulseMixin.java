package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.flight.FreeFlightPrediction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class FreeFlightClientImpulseMixin {
    @Inject(method = "handleSetEntityMotion", at = @At("RETURN"))
    private void mxt$receivedVelocity(ClientboundSetEntityMotionPacket packet, CallbackInfo callback) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && packet.id() == player.getId() && packet.movement().lengthSqr() > 1e-6)
            FreeFlightPrediction.impulse(player);
    }

    @Inject(method = "handleExplosion", at = @At("RETURN"))
    private void mxt$receivedExplosion(ClientboundExplodePacket packet, CallbackInfo callback) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && packet.playerKnockback().filter(velocity -> velocity.lengthSqr() > 1e-6).isPresent())
            FreeFlightPrediction.impulse(player);
    }
}
