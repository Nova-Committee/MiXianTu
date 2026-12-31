package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cost.builtin.AuraCost;
import com.iafenvoy.mxt.data.cultivation.Cultivation;
import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.iafenvoy.mxt.event.CultivationAdvanceEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.cultivation.CultivationAdvance.*;
import com.iafenvoy.mxt.runtime.world.AuraResult;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.action.NoOpAction;
import com.iafenvoy.saturn.data.cost.builtin.ResourceCost;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.runtime.resulting.Failures;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.FormulaContexts;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CultivationSimulation {
    private CultivationSimulation() {
    }

    static Receipt run(Source source, Request request, long first, boolean commit) {
        if (source.tribulation()) return CultivationAdvance.empty(request, Stop.TRIBULATION);
        if (source.session() != null && source.session().invalid)
            return CultivationAdvance.empty(request, Stop.UNAVAILABLE);
        OfflineCultivatorEntity body = source.draft();
        CompoundTag extensions = source.session() != null && source.session().context != null ? source.session().context.extensions().copy() : new CompoundTag();
        Cultivator view = new Cultivator(body, extensions);
        CultivationAttachment spirit = view.cultivation();
        ResourceHolderAttachment resources = view.resources();
        Holder<Cultivation> method = spirit.cultivation().orElse(null);
        if (!spirit.cultivating() || method == null || source.player() != null && !source.player().isAlive())
            return CultivationAdvance.empty(request, Stop.INACTIVE);
        Cultivation definition = method.value();
        AuraResult aura = body.cachedEnvironment();
        Map<Identifier, Double> before = progress(spirit);
        Map<Identifier, Double> balances = CultivationAdvance.balances(body);
        Map<Identifier, Double> fees = new HashMap<>();
        long accepted = 0;
        Stop stop = barrier(CultivationAdvance.routes(body));
        while (stop == Stop.COMPLETE && accepted < request.until() - request.from()) {
            if (accepted == CultivationAdvance.BATCH_TICKS) {
                stop = Stop.BATCH_LIMIT;
                break;
            }
            long time = first + accepted;
            FormulaContext context = FormulaContexts.forEntity(body);
            if (!CultivationMethodService.canCultivateInEnvironment(spirit, body, aura, context) || !definition.tickCondition().test(body, context) || !definition.cultivateCondition().test(body, context)) {
                stop = Stop.CONDITIONS;
                break;
            }
            boolean due = time >= spirit.nextCultivateTick();
            if (definition.tickAction() != NoOpAction.INSTANCE || due && definition.cultivateAction() != NoOpAction.INSTANCE || NeoForge.EVENT_BUS.post(new CultivationAdvanceEvent(view, request.from() + accepted)).isCanceled()) {
                stop = Stop.CHOICE;
                break;
            }
            if (due && definition.costs().stream().anyMatch(cost -> !(cost instanceof ResourceCost))) {
                stop = definition.costs().stream().anyMatch(AuraCost.class::isInstance) ? Stop.SHARED_POOL : Stop.CHOICE;
                break;
            }
            // Recovery and conversion precede payment. Reject the entire tick if its bill fails.
            CultivationAttachment previous = spirit.copy();
            ResourceHolderAttachment account = resources.copy();
            Result<CultivationMethodService.CultivationStep> result = CultivationMethodService.simulate(body, method, aura, time, context);
            if (result.getData().isEmpty()) {
                spirit = previous;
                resources = account;
                stop = result.getFailure().orElse(null) == Failures.INVALID_FORMULA ? Stop.INVALID_FORMULA : Stop.INSUFFICIENT_RESOURCE;
                break;
            }
            result.getData().orElseThrow().paidCosts().forEach((key, amount) -> fees.merge(key, amount, Double::sum));
            accepted++;
            stop = barrier(CultivationAdvance.routes(body));
        }
        Map<Identifier, Double> gains = progress(spirit);
        Map<Identifier, Double> changes = new HashMap<>();
        resources.values().forEach((key, value) -> changes.put(HolderHelper.id(key), value));
        subtract(gains, before);
        subtract(changes, balances);
        Receipt receipt = new Receipt(request, accepted, stop, gains, changes, fees);
        if (commit && accepted > 0) apply(source, spirit, resources, receipt);
        return receipt;
    }

    private static Stop barrier(List<Route> routes) {
        boolean eligible = false;
        for (Route route : routes) {
            if (route.barrier() == Stop.BREAKTHROUGH || route.barrier() == Stop.TRIBULATION) return route.barrier();
            if (!route.eligible()) continue;
            eligible = true;
            if (route.barrier() != Stop.COMPLETE) return route.barrier();
        }
        return eligible ? Stop.COMPLETE : Stop.CONDITIONS;
    }

    private static Map<Identifier, Double> progress(CultivationAttachment spirit) {
        Map<Identifier, Double> result = new HashMap<>();
        spirit.cultivationProgresses().forEach((key, value) -> result.put(HolderHelper.id(key), value));
        return result;
    }

    private static void subtract(Map<Identifier, Double> values, Map<Identifier, Double> before) {
        before.forEach((key, value) -> values.merge(key, -value, Double::sum));
        values.values().removeIf(value -> value == 0);
    }

    private static void apply(Source source, CultivationAttachment spirit, ResourceHolderAttachment resources, Receipt receipt) {
        OfflineCultivationSavedData.Session session = source.session();
        Avatar host = session == null ? source.player() : session.body;
        CultivationAttachment target = session == null ? host.getData(MxtAttachments.CULTIVATION) : session.spirit;
        ResourceHolderAttachment account = session == null ? host.getData(SaturnAttachments.RESOURCE_HOLDER) : session.resources;
        spirit.cultivationProgresses().forEach(target::setCultivationProgress);
        target.scheduleCultivateTick(spirit.nextCultivateTick() - receipt.advanced());
        resources.values().forEach((key, value) -> {
            if (account.contains(key) && account.get(key) == value) return;
            ResourceHolderAttachment.Audit audit = resources.audit(key);
            if (audit == null) account.set(key, value);
            else
                account.set(key, value, audit.minSnapshot(), audit.maxSnapshot(), audit.lastChangedTick(), audit.source());
        });
        target.recordAdvance(new CultivationAttachment.AdvanceStamp(receipt.request().operation(), receipt.request().member(), receipt.end()));
        if (session != null) {
            session.ticks += receipt.advanced();
            OfflineCultivationService.data(source.level().getServer()).setDirty();
        }
        if (host == null && session.context != null) {
            FormulaContext context = FormulaContexts.forEntity(source.draft());
            for (Holder<Aura> aura : spirit.cultivationProgresses().keySet())
                MinorStageService.record(target, session.context.stages(), aura, context);
        }
        if (host != null) {
            FormulaContext context = FormulaContexts.forEntity(host);
            for (Holder<Aura> aura : spirit.cultivationProgresses().keySet())
                if (receipt.progress().containsKey(HolderHelper.id(aura)))
                    MinorStageService.refresh(host, aura, context);
        }
    }
}
