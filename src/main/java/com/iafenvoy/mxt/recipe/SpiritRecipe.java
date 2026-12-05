package com.iafenvoy.mxt.recipe;

import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeBookCategory;
import org.jspecify.annotations.NonNull;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A recipe the spirit crafting table matches against its own 3x3 grid. Placement is answered by each type: the
 * pattern for a shaped recipe, the ingredient list for a shapeless one. Leaving it impossible - a plain grid
 * recipe with no placement - makes the recipe manager warn about it on every load.
 */
public interface SpiritRecipe extends Recipe<SpiritCraftingInput> {
    Codec<Map<Holder<Aura>, NumberProvider>> AURA_CODEC = Codec.unboundedMap(Aura.CODEC, NumberProvider.CODEC);

    Map<Holder<Aura>, NumberProvider> aura();

    // An invalid amount makes the entire recipe unavailable.
    default Map<Holder<Aura>, Double> auraAmounts(FormulaContext context) {
        Map<Holder<Aura>, Double> amounts = new LinkedHashMap<>();
        for (Map.Entry<Holder<Aura>, NumberProvider> entry : this.aura().entrySet()) {
            double amount = entry.getValue().evaluate(context);
            if (!Double.isFinite(amount) || amount <= 0.0D) return Map.of();
            amounts.put(entry.getKey(), amount);
        }
        return Collections.unmodifiableMap(amounts);
    }

    ItemStackTemplate result();

    @Override
    default @NonNull ItemStack assemble(@NonNull SpiritCraftingInput input) {
        return this.result().create();
    }

    @Override
    default boolean showNotification() {
        return true;
    }

    @Override
    default @NonNull String group() {
        return "mxt.spirit_crafting";
    }

    @Override
    default @NonNull RecipeBookCategory recipeBookCategory() {
        return new RecipeBookCategory();
    }

    default boolean hasAuraCost() {
        return !this.aura().isEmpty();
    }
}
