package com.iafenvoy.mxt.compat.playerrevive;

import com.iafenvoy.mxt.data.item.PillBinding;
import com.iafenvoy.mxt.runtime.formation.FormationProtection;
import com.iafenvoy.mxt.runtime.item.ItemBindingService;
import com.iafenvoy.mxt.runtime.item.PillService;
import com.iafenvoy.mxt.runtime.item.QualityService;
import com.iafenvoy.saturn.runtime.resulting.Failure;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.UseCooldown;
import net.minecraft.world.item.component.UseRemainder;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract;

import java.util.Optional;

@EventBusSubscriber
public final class PlayerRevivePillInteraction {
    private PlayerRevivePillInteraction() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer helper)
                || !(event.getTarget() instanceof ServerPlayer target) || !(event.getLevel() instanceof ServerLevel level)
                || helper == target || !PlayerReviveCompat.isDowned(target)) return;

        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) return;
        ItemBindingService.PillResolution dose = ItemBindingService.resolvePill(level.registryAccess(), stack);
        Holder<PillBinding> binding = dose.identity().orElse(null);
        if (binding == null || !binding.value().feedDowned() || dose.effects().isEmpty()) return;

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        if (!helper.isAlive() || PlayerReviveCompat.isDowned(helper) || !helper.isWithinEntityInteractionRange(target, 0.0D)
                || !PlayerReviveAccess.mayHelp(helper, target)
                || FormationProtection.prevented(level, FormationProtection.Action.ENTITY_INTERACT, target.blockPosition(), helper.getUUID())
                || helper.getCooldowns().isOnCooldown(stack)) return;

        Optional<Failure> refusal = QualityService.check(target, stack);
        if (refusal.isPresent()) {
            QualityService.notifyCannotUse(helper, refusal.orElseThrow());
            return;
        }
        if (!PlayerReviveCompat.isDowned(target) || helper.getMainHandItem() != stack || stack.isEmpty()) return;

        int count = stack.getCount();
        UseRemainder remainder = stack.get(DataComponents.USE_REMAINDER);
        UseCooldown cooldown = stack.get(DataComponents.USE_COOLDOWN);
        if (cooldown != null) cooldown.apply(stack, helper);
        stack.consume(1, helper);
        if (remainder != null) {
            ItemStack remaining = remainder.convertIntoRemainder(stack, count, helper.hasInfiniteMaterials(), helper.getInventory()::placeItemBackInInventory);
            if (remaining != stack) helper.setItemInHand(InteractionHand.MAIN_HAND, remaining);
        }
        PillService.registerUse(target, binding);
        PillService.apply(target, dose.effects().orElseThrow());
        event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
    }
}
