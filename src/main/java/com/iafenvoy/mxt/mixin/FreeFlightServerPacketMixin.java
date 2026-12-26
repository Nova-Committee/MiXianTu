package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.flight.FreeFlightPermission;
import com.iafenvoy.mxt.runtime.flight.FreeFlightService;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class FreeFlightServerPacketMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "handlePlayerAbilities", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;getAbilities()Lnet/minecraft/world/entity/player/Abilities;"), cancellable = true)
    private void mxt$freeFlightToggle(ServerboundPlayerAbilitiesPacket packet, CallbackInfo callback) {
        if (FreeFlightService.handleToggle(this.player, packet.isFlying())) callback.cancel();
    }

    @ModifyExpressionValue(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;mayFly()Z"))
    private boolean mxt$freeFlightFloatingAllowance(boolean allowed) {
        return allowed && (!FreeFlightPermission.owns(this.player) || this.player.getAbilities().flying || FreeFlightPermission.external(this.player));
    }

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;clampHorizontal(D)D", ordinal = 0), cancellable = true)
    private void mxt$validateFreeFlightMovement(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        if (!packet.hasPosition()) return;
        Vec3 target = new Vec3(packet.getX(this.player.getX()), packet.getY(this.player.getY()), packet.getZ(this.player.getZ()));
        if (!FreeFlightService.acceptMovement(this.player, target)) {
            ((ServerGamePacketListenerImpl) (Object) this).teleport(this.player.getX(), this.player.getY(), this.player.getZ(), packet.getYRot(this.player.getYRot()), packet.getXRot(this.player.getXRot()));
            callback.cancel();
        }
    }
}
