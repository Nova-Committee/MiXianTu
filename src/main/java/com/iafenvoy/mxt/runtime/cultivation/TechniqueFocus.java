package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.TechniqueAttachment;
import com.iafenvoy.mxt.data.cost.context.CostSources;
import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.data.progression.ProgressionHolder;
import com.iafenvoy.mxt.event.TechniqueActivationEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.saturn.data.cost.CostPayment;
import com.iafenvoy.saturn.data.cost.Debit;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.runtime.resulting.Failures;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;

import java.util.*;

public final class TechniqueFocus {
    private static final ThreadLocal<Set<UUID>> SWITCHING = ThreadLocal.withInitial(HashSet::new);

    private TechniqueFocus() {
    }

    public static Result<Void> select(LivingEntity entity, Holder<Technique> technique) {
        if (entity.level().isClientSide()) return Result.failure(Failures.SERVER_ONLY);
        Technique.Focus focus = technique.value().focus().orElse(null);
        TechniqueAttachment data = entity.getExistingData(MxtAttachments.TECHNIQUE).orElse(null);
        if (focus == null || data == null || !data.learnedTechniques().contains(technique))
            return Result.failure(Failures.CONDITIONS);
        Identifier id = HolderHelper.id(technique);
        TechniqueAttachment.FocusSlot slot = data.focus(focus.group());
        if (slot.technique().filter(id::equals).isPresent()) return Result.success();
        long now = entity.level().getGameTime();
        if (now < slot.lockedUntil()) return Result.failure(Failures.COOLDOWN);
        Set<UUID> switching = SWITCHING.get();
        if (!switching.add(entity.getUUID())) return Result.failure(Failures.CONDITIONS);
        try {
            FormulaContext formula = FormulaContext.of(entity);
            if (!focus.condition().test(entity, formula)) return Result.failure(Failures.CONDITIONS);
            if (NeoForge.EVENT_BUS.post(new TechniqueActivationEvent(entity, List.of(technique), Optional.empty(), formula)).isCanceled())
                return Result.failure(Failures.CANCELLED);
            Result<List<Debit>> payment = CostPayment.pay(focus.switchCosts(), CostContext.of(entity, formula, CostSources.TECHNIQUE_FOCUS));
            if (payment.getFailure().isPresent()) return Result.failure(payment.getFailure().orElseThrow());
            data.setFocus(focus.group(), new TechniqueAttachment.FocusSlot(Optional.of(id), now + focus.cooldownTicks()));
            return Result.success();
        } finally {
            switching.remove(entity.getUUID());
            if (switching.isEmpty()) SWITCHING.remove();
        }
    }

    public static Result<Void> clear(LivingEntity entity, Identifier group) {
        if (entity.level().isClientSide()) return Result.failure(Failures.SERVER_ONLY);
        TechniqueAttachment data = entity.getExistingData(MxtAttachments.TECHNIQUE).orElse(null);
        if (data == null || data.focus(group).technique().isEmpty()) return Result.success();
        data.setFocus(group, new TechniqueAttachment.FocusSlot(Optional.empty(), data.focus(group).lockedUntil()));
        return Result.success();
    }

    public static Optional<Holder<Technique>> active(Entity entity, Identifier group) {
        return entity.getExistingData(MxtAttachments.TECHNIQUE).flatMap(data -> data.focus(group).technique()
                .flatMap(id -> MxtDatapackRegistries.holder(entity.registryAccess(), MxtResourceKeys.TECHNIQUE, id))
                .filter(holder -> data.learnedTechniques().stream().anyMatch(learned -> learned.is(HolderHelper.id(holder))))
                .filter(holder -> holder.value().focus().map(Technique.Focus::group).filter(group::equals).isPresent()));
    }

    public static int level(Entity entity, Identifier group) {
        return active(entity, group).map(technique -> {
            ProgressionHolder<Technique> levels = entity.getData(MxtAttachments.TECHNIQUE).techniqueLevels();
            return levels.current(technique).map(current -> Math.max(0, levels.rank(technique, current) + 1)).orElse(1);
        }).orElse(0);
    }
}
