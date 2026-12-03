package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.compat.ysm.YsmMountPose;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.elfmcys.yesstevemodel.oOoO0oOOOoo00oOoOO0OOooo", remap = false)
public abstract class YsmMountPoseMixin {
    // YSM 2.6.5 chooses a seated clip from the vehicle alone; remove this hook once it honors shouldRiderSit.
    @ModifyExpressionValue(method = "OO0OoO00ooOOo0o00O000OoO(Lcom/elfmcys/yesstevemodel/OoOo0OOOoo0o0oOOoooooo0O;)Lcom/elfmcys/yesstevemodel/Ooooo0o000oo0ooOo0o0O0o0;", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;getVehicle()Lnet/minecraft/world/entity/Entity;", ordinal = 0), require = 0)
    private @Nullable Entity mxt$selectSeatedMount(@Nullable Entity vehicle) {
        return YsmMountPose.seatedVehicle(vehicle);
    }
}
