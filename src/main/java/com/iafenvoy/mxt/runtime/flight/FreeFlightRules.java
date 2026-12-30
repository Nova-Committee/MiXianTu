package com.iafenvoy.mxt.runtime.flight;

import com.iafenvoy.mxt.api.OngoingConsumption.Kind;
import com.iafenvoy.mxt.api.OngoingConsumption.Rate;
import com.iafenvoy.mxt.data.ability.type.FreeFlightAbilityType;
import com.iafenvoy.mxt.event.CollectConsumptionEvent;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.cost.CostPayment;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.LivingEntity;

final class FreeFlightRules {
    private FreeFlightRules() {
    }

    static Selection select(LivingEntity player, FormulaContext context) {
        AbilityAttachment grants = player.getExistingData(SaturnAttachments.ABILITY_HOLDER).orElse(null);
        LivingFlightService.State state = LivingFlightService.existing(player);
        if (grants == null && state == null) return null;
        Registry<Ability> registry = player.registryAccess().lookupOrThrow(SaturnResourceKeys.ABILITY);
        Selection best = null;
        if (grants != null)
            for (Holder<Ability> grant : grants.sources().keys()) {
                ResourceKey<Ability> key = grant.unwrapKey().orElse(null);
                if (key != null) best = choose(player, context, registry, key, best);
            }
        if (state != null)
            for (Identifier id : state.temporary.keys())
                best = choose(player, context, registry, ResourceKey.create(SaturnResourceKeys.ABILITY, id), best);
        return best;
    }

    private static Selection choose(LivingEntity entity, FormulaContext context, Registry<Ability> registry, ResourceKey<Ability> key, Selection best) {
        Holder.Reference<Ability> current = registry.get(key).orElse(null);
        if (current == null || !(current.value().type() instanceof FreeFlightAbilityType type)) return best;
        if (best != null && (type.priority() < best.type.priority() || type.priority() == best.type.priority() && key.identifier().compareTo(best.key.identifier()) >= 0))
            return best;
        Ability ability = current.value();
        return ability.condition().test(entity, context) && type.conditions().test(entity, context) ? new Selection(key, ability, type) : best;
    }

    static boolean pay(LivingEntity player, Selection selection, FormulaContext formula, boolean starting) {
        return payment(player, selection, formula, starting, false);
    }

    static boolean payment(LivingEntity player, Selection selection, FormulaContext formula, boolean starting, boolean simulate) {
        FreeFlightAbilityType.Fees fees = selection.type().fees();
        if (selection.ability().costs().isEmpty() && (!starting || fees.takeoff().isEmpty())) return true;
        CostContext context = CostContext.of(player, formula, "FREE_FLIGHT");
        CostPayment payment = CostPayment.of(context);
        if (!priceUpkeep(player, selection, formula, starting, payment)) return false;
        if (starting && payment.price(fees.takeoff(), context).isPresent()) return false;
        return (simulate ? payment.simulateExact() : payment.settleExact()).getFailure().isEmpty();
    }

    static void quote(CollectConsumptionEvent event, Selection selection) {
        LivingEntity player = event.getEntity();
        FormulaContext formula = FormulaContext.of(player);
        CostPayment payment = CostPayment.of(CostContext.of(player, formula, "FREE_FLIGHT"));
        if (!priceUpkeep(player, selection, formula, false, payment)) event.incomplete();
        else
            payment.resources().forEach((id, amount) -> event.add(new Rate(selection.key().identifier(), Kind.RESOURCE, id, amount, selection.type().fees().interval())));
    }

    private static boolean priceUpkeep(LivingEntity player, Selection selection, FormulaContext formula, boolean starting, CostPayment payment) {
        FreeFlightAbilityType.Fees fees = selection.type().fees();
        if (payment.price(selection.ability().costs()).isPresent()) return false;
        double factor = player.isSprinting() ? fees.sprintMultiplier().evaluate(formula) : 1;
        if (!starting && player.getKnownMovement().lengthSqr() < 0.0004)
            factor *= fees.hoverMultiplier().evaluate(formula);
        return Double.isFinite(factor) && factor >= 0 && payment.scale(_ -> true, factor).isEmpty();
    }

    record Selection(ResourceKey<Ability> key, Ability ability, FreeFlightAbilityType type) {
    }
}
