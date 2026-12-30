package com.iafenvoy.mxt.api;

import com.iafenvoy.mxt.registry.MxtDataComponents;
import com.iafenvoy.mxt.runtime.talisman.BrushPigmentService;
import net.minecraft.world.item.ItemStack;

/**
 * Implement on a single-stack item. Storage must travel with stack copies and synchronize to clients.
 */
public interface TalismanBrush {
    /**
     * Returns the current nonnegative pigment balance.
     */
    default int pigment(ItemStack brush) {
        return brush.getOrDefault(MxtDataComponents.BRUSH_PIGMENT, 0);
    }

    /**
     * Writes an exact balance to this stack only. Override together with pigment for custom storage.
     */
    default void setPigment(ItemStack brush, int amount) {
        brush.set(MxtDataComponents.BRUSH_PIGMENT, amount);
    }

    /**
     * Maximum stored units.
     */
    default int capacity(ItemStack brush) {
        return BrushPigmentService.capacity();
    }

    /**
     * Units per whole refill item. Zero disables refills.
     */
    default int perPortion(ItemStack brush) {
        return BrushPigmentService.perPortion();
    }

    /**
     * Selects compatible refill items for slot and cursor interactions.
     */
    default boolean accepts(ItemStack brush, ItemStack pigment) {
        return BrushPigmentService.isPigment(pigment);
    }
}
