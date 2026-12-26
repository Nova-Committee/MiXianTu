package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.runtime.item.ItemBindingService;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerWeaponHitMixin {
    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean mxt$trackWeaponHit(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        if ((Object) this instanceof ServerPlayer player)
            return ItemBindingService.trackWeaponHit(player, target, source, () -> original.call(target, source, damage));
        return original.call(target, source, damage);
    }
}
