package com.iafenvoy.mxt.mixin;

import com.iafenvoy.mxt.compat.jade.EntityResourceBarComponentProvider;
import com.iafenvoy.saturn.screen.resourcebar.ResourceBarFixedEntry;
import net.neoforged.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ResourceBarFixedEntry.class, remap = false)
public abstract class SaturnResourceBarFixedEntryMixin {
    @Inject(method = "visible", at = @At("HEAD"), cancellable = true)
    private void mxt$useJadeTooltip(CallbackInfoReturnable<Boolean> callback) {
        if (ModList.get().isLoaded("jade") && EntityResourceBarComponentProvider.showingTargetBars())
            callback.setReturnValue(false);
    }
}
