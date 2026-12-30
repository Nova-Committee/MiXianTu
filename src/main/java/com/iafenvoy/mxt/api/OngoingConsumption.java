package com.iafenvoy.mxt.api;

import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cost.context.CostSources;
import com.iafenvoy.mxt.data.formation.Formation;
import com.iafenvoy.mxt.data.formation.FormationIntervals;
import com.iafenvoy.mxt.event.CollectConsumptionEvent;
import com.iafenvoy.mxt.runtime.formation.FormationInstance;
import com.iafenvoy.mxt.runtime.formation.FormationService.MaintainRule;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.Map;

/**
 * Server-thread projections of recurring demand before supply sharing. Never settles a bill.
 */
public interface OngoingConsumption {
    /**
     * Aura identities and resource accounts occupy distinct registries.
     */
    enum Kind {AURA, RESOURCE}

    /**
     * One recurring component. Source is the declaration ID, not the payer.
     */
    record Rate(Identifier source, Kind kind, Identifier target, double amount, int intervalTicks) {
        public Rate {
            if (!Double.isFinite(amount) || amount < 0 || intervalTicks <= 0) throw new IllegalArgumentException();
        }

        /**
         * Nominal units per second at 20 ticks per second.
         */
        public double perSecond() {
            return this.amount * 20.0 / this.intervalTicks;
        }
    }

    /**
     * False completeness means at least one source could not be priced.
     */
    record Quote(List<Rate> rates, boolean complete) {
        public Quote {
            rates = List.copyOf(rates);
        }

        /**
         * Sums one target across all successfully quoted sources.
         */
        public double perSecond(Kind kind, Identifier target) {
            return this.rates.stream().filter(r -> r.kind == kind && r.target.equals(target)).mapToDouble(Rate::perSecond).sum();
        }
    }

    /**
     * Owner share of the next upkeep after the supplied aura and the formation's current stock.
     */
    static Quote formation(FormationInstance instance, Formation definition, ResourceHolderAttachment account, FormulaContext formula, Map<Holder<Aura>, Double> supplied) {
        Map<Holder<Aura>, Double> capacity = definition.storage().map(s -> MaintainRule.capacities(s, formula)).orElse(Map.of());
        CostContext context = CostContext.account(account, null, formula, CostSources.FORMATION_MAINTENANCE);
        MaintainRule.PaymentPlan plan = MaintainRule.plan(definition, context, supplied, instance.stored(), capacity);
        if (plan == null) return new Quote(List.of(), false);
        return new Quote(plan.fromOwner().entrySet().stream().map(e -> new Rate(instance.formation(), Kind.RESOURCE, e.getKey(), e.getValue(), FormationIntervals.PERIOD)).toList(), true);
    }

    /**
     * Includes active cultivation, channelled skills, free flight and contributions from CollectConsumptionEvent.
     */
    static Quote query(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level) || !level.getServer().isSameThread())
            return new Quote(List.of(), false);
        return NeoForge.EVENT_BUS.post(new CollectConsumptionEvent(entity)).snapshot();
    }
}
