package com.iafenvoy.mxt.runtime.flight;

import com.iafenvoy.mxt.MiXianTu;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForgeMod;

public final class FreeFlightPermission {
    private static final Identifier ID = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "free_flight");
    private static final AttributeModifier GRANT = new AttributeModifier(ID, 1, AttributeModifier.Operation.ADD_VALUE);

    private FreeFlightPermission() {
    }

    public static boolean owns(Player player) {
        AttributeInstance attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        return attribute != null && attribute.hasModifier(ID);
    }

    public static boolean external(Player player) {
        if (player.isCreative() || player.isSpectator()) return true;
        AttributeInstance attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (attribute == null || !attribute.hasModifier(ID)) return player.mayFly();
        double base = attribute.getBaseValue();
        double multiplyBase = 0;
        double multiplyTotal = 1;
        for (AttributeModifier modifier : attribute.getModifiers()) {
            if (modifier.id().equals(ID)) continue;
            switch (modifier.operation()) {
                case ADD_VALUE -> base += modifier.amount();
                case ADD_MULTIPLIED_BASE -> multiplyBase += modifier.amount();
                case ADD_MULTIPLIED_TOTAL -> multiplyTotal *= 1 + modifier.amount();
            }
        }
        return base * (1 + multiplyBase) * multiplyTotal > 0;
    }

    public static void update(Player player, boolean wanted) {
        AttributeInstance attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (attribute == null || attribute.hasModifier(ID) == wanted) return;
        if (wanted) attribute.addTransientModifier(GRANT);
        else attribute.removeModifier(ID);
    }
}
