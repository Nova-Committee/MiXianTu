package com.iafenvoy.mxt.runtime.flight;

import com.iafenvoy.mxt.data.ability.type.FreeFlightAbilityType;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.cost.Cost;
import com.iafenvoy.saturn.data.cost.CostPayment;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

final class FreeFlightRules {
    private FreeFlightRules() {
    }

    static Selection select(ServerPlayer player, FormulaContext context) {
        AbilityAttachment grants = player.getExistingData(SaturnAttachments.ABILITY_HOLDER).orElse(null);
        if (grants == null) return null;
        Registry<Ability> registry = player.registryAccess().lookupOrThrow(SaturnResourceKeys.ABILITY);
        Selection best = null;
        for (Holder<Ability> grant : grants.sources().keys()) {
            ResourceKey<Ability> key = grant.unwrapKey().orElse(null);
            if (key == null) continue;
            Holder.Reference<Ability> current = registry.get(key).orElse(null);
            if (current == null || !(current.value().type() instanceof FreeFlightAbilityType type)) continue;
            if (best != null && (type.priority() < best.type.priority() || type.priority() == best.type.priority() && key.identifier().compareTo(best.key.identifier()) >= 0))
                continue;
            Ability ability = current.value();
            if (ability.condition().test(player, context) && type.conditions().test(player, context))
                best = new Selection(key, ability, type);
        }
        return best;
    }

    static boolean pay(ServerPlayer player, Selection selection, FormulaContext formula, boolean starting) {
        FreeFlightAbilityType.Fees fees = selection.type().fees();
        List<Cost> upkeep = selection.ability().costs();
        if (upkeep.isEmpty() && (!starting || fees.takeoff().isEmpty())) return true;
        CostContext context = CostContext.of(player, formula, "FREE_FLIGHT");
        CostPayment payment = CostPayment.of(context);
        if (payment.price(upkeep).isPresent()) return false;
        double factor = player.isSprinting() ? fees.sprintMultiplier().evaluate(formula) : 1;
        if (!starting && player.getKnownMovement().lengthSqr() < 0.0004)
            factor *= fees.hoverMultiplier().evaluate(formula);
        if (!Double.isFinite(factor) || factor < 0 || payment.scale(transaction -> true, factor).isPresent())
            return false;
        if (starting && payment.price(fees.takeoff(), context).isPresent()) return false;
        return payment.settleExact().getFailure().isEmpty();
    }

    record Selection(ResourceKey<Ability> key, Ability ability, FreeFlightAbilityType type) {
    }
}
