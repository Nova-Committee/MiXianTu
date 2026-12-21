package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.shield.ShieldService;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PlayerShieldMixin {
    @Shadow
    public ServerPlayer player;

    // Reject before vanilla can accept the packet's absolute target after a small collision discrepancy.
    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"), cancellable = true)
    private void mxt$guardMove(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        ServerPlayer p = this.player;
        if (ShieldService.blocked(p, packet.getX(p.getX()), packet.getY(p.getY()), packet.getZ(p.getZ()))) {
            p.connection.teleport(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
            ci.cancel();
        }
    }
}
