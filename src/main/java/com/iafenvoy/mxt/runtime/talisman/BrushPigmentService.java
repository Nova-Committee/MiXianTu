package com.iafenvoy.mxt.runtime.talisman;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.api.TalismanBrush;
import com.iafenvoy.mxt.config.MxtServerConfig;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The brush's own store of pigment: which items feed it, how much it holds, how a dip adds to it and how much it contains.
 *
 * <p>The default brush uses the pigment tag and server settings. Other tools can override either rule.
 *
 * <p>Pigment is the tool's state, not a price a payer owns, so it never goes through {@code Cost} - the same
 * exception the aura store of a talisman carrier already is. The tool store stays independent of how a workflow calculates its charge.
 */
public final class BrushPigmentService {
    /**
     * Every item a brush can be fed, one portion per item; the station's pigment slot accepts exactly these.
     */
    public static final TagKey<Item> PIGMENT = TagKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "brush_pigment"));

    private BrushPigmentService() {
    }

    public static boolean isBrush(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof TalismanBrush;
    }

    public static int capacity(ItemStack brush) {
        return isBrush(brush) ? Math.max(0, ((TalismanBrush) brush.getItem()).capacity(brush)) : 0;
    }

    public static boolean accepts(ItemStack brush, ItemStack pigment) {
        return isBrush(brush) && !pigment.isEmpty() && ((TalismanBrush) brush.getItem()).accepts(brush, pigment);
    }

    public static boolean isPigment(ItemStack stack) {
        return stack.is(PIGMENT);
    }

    public static int pigment(ItemStack stack) {
        return isBrush(stack) ? Math.max(0, ((TalismanBrush) stack.getItem()).pigment(stack)) : 0;
    }

    /**
     * Whether this stack is a brush that still has pigment in it; the formula list and every stroke ask this.
     */
    public static boolean isReady(ItemStack stack) {
        return isBrush(stack) && pigment(stack) > 0;
    }

    public static int capacity() {
        return MxtServerConfig.INSTANCE.talisman.brushCapacity.getValue();
    }

    /**
     * What one item of pigment is worth; the dip is the only reader.
     */
    public static int perPortion() {
        return MxtServerConfig.INSTANCE.talisman.pigmentPerItem.getValue();
    }

    /**
     * The whole portions this brush still has room for, so a dip never takes more than it can hold.
     */
    public static int portionsThatFit(ItemStack brush) {
        int per = isBrush(brush) ? ((TalismanBrush) brush.getItem()).perPortion(brush) : 0;
        return per <= 0 ? 0 : Math.max(0, (capacity(brush) - pigment(brush)) / per);
    }

    public static boolean isFull(ItemStack brush) {
        return portionsThatFit(brush) <= 0;
    }

    /**
     * Adds as many of {@code portions} as still fit, and answers how much pigment that was.
     */
    public static int dip(ItemStack brush, int portions) {
        int fitting = Math.min(portions, portionsThatFit(brush));
        if (fitting <= 0) return 0;
        int added = fitting * ((TalismanBrush) brush.getItem()).perPortion(brush);
        ((TalismanBrush) brush.getItem()).setPigment(brush, pigment(brush) + added);
        return added;
    }

    /**
     * Feeds one portion from the slot into the brush, which is one item: the click is the vanilla bundle's, but a
     * brush takes a portion at a time rather than whatever fits. Zero means the brush had no room for it.
     */
    public static int dipFromSlot(ItemStack brush, Slot slot, Player player) {
        if (!accepts(brush, slot.getItem()) || portionsThatFit(brush) <= 0) return 0;
        ItemStack taken = slot.safeTake(1, 1, player);
        return taken.isEmpty() ? 0 : dip(brush, 1);
    }

    /**
     * The same, for a brush that sits in a slot and is fed from the stack on the cursor.
     */
    public static int dipFromCarried(ItemStack brush, ItemStack carried) {
        if (!accepts(brush, carried) || portionsThatFit(brush) <= 0) return 0;
        carried.shrink(1);
        return dip(brush, 1);
    }

    public static boolean hasPigment(ItemStack brush, int required) {
        return required <= 0 || pigment(brush) >= required;
    }

    public static boolean consume(ItemStack brush, int amount) {
        if (!isBrush(brush) || amount < 0 || !hasPigment(brush, amount)) return false;
        ((TalismanBrush) brush.getItem()).setPigment(brush, pigment(brush) - amount);
        return true;
    }
}
