package com.iafenvoy.mxt.runtime.formation;

import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Exact item/component matching in an owned, directly writable inventory on the server thread.
 */
final class FormationMaterials {
    private final Container inventory;
    private final Int2ObjectMap<ItemStack> before = new Int2ObjectLinkedOpenHashMap<>(), after = new Int2ObjectLinkedOpenHashMap<>();

    FormationMaterials(Container inventory) {
        this.inventory = inventory;
    }

    boolean plan(List<ItemStack> materials) {
        for (ItemStack material : materials) {
            if (material.isEmpty()) return false;
            int needed = material.getCount();
            for (int i = 0; i < this.inventory.getContainerSize() && needed > 0; i++) {
                ItemStack stack = this.after.getOrDefault(i, this.inventory.getItem(i));
                if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, material)) continue;
                if (!this.before.containsKey(i)) this.before.put(i, stack.copy());
                int take = Math.min(needed, stack.getCount());
                this.after.put(i, stack.copyWithCount(stack.getCount() - take));
                needed -= take;
            }
            if (needed > 0) return false;
        }
        return true;
    }

    boolean applied() {
        return this.after.int2ObjectEntrySet().stream().allMatch(e -> ItemStack.matches(this.inventory.getItem(e.getIntKey()), e.getValue()));
    }

    boolean unchanged() {
        return this.before.int2ObjectEntrySet().stream().allMatch(e -> ItemStack.matches(this.inventory.getItem(e.getIntKey()), e.getValue()));
    }

    void apply(boolean rollback) {
        (rollback ? this.before : this.after).forEach((slot, stack) -> this.inventory.setItem(slot, stack.copy()));
        this.inventory.setChanged();
    }
}
