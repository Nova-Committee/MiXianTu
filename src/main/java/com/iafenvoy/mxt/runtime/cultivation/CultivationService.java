package com.iafenvoy.mxt.runtime.cultivation;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cost.context.CostSources;
import com.iafenvoy.mxt.data.cultivation.CultivateConditions;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.mxt.data.trigger.MxtTriggerSignals;
import com.iafenvoy.mxt.event.CultivationBreakEvent.Post;
import com.iafenvoy.mxt.event.CultivationBreakEvent.Pre;
import com.iafenvoy.mxt.event.TerminalCultivationEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtCriteriaTriggers;
import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.mxt.runtime.MxtProfilerSources;
import com.iafenvoy.mxt.runtime.resulting.MessageFailure;
import com.iafenvoy.mxt.runtime.resulting.failures.CultivationFailure;
import com.iafenvoy.mxt.runtime.tribulation.TribulationService;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.cost.CostDisplay;
import com.iafenvoy.saturn.data.cost.CostPayment;
import com.iafenvoy.saturn.data.cost.Debit;
import com.iafenvoy.saturn.data.cost.context.CostContext;
import com.iafenvoy.saturn.profiling.ProfilerScope;
import com.iafenvoy.saturn.profiling.ServerProfiling;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.runtime.resource.ResourceService;
import com.iafenvoy.saturn.runtime.resulting.Failure;
import com.iafenvoy.saturn.runtime.resulting.Failures;
import com.iafenvoy.saturn.runtime.resulting.Result;
import com.iafenvoy.saturn.runtime.trigger.TriggerPublishing;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.MiscUtil;
import com.iafenvoy.saturn.util.chain.Chain;
import com.iafenvoy.saturn.util.codec.RegistryCodecs;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import com.iafenvoy.saturn.util.formula.NumberProvider;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/**
 * Server-side breakthrough transaction; callers evaluate content conditions before payment is committed. A
 * chain is identified by its aura, which is why the aura-keyed methods are the core: the id-keyed overloads
 * exist for callers that hold only a name, and they resolve that name against the aura registry.
 */
public final class CultivationService {
    private static final double PROGRESS_EPSILON = 1.0E-7D;
    // Guards the segment total against a breakthrough requirement whose own formula reads minor_stage.
    private static final ThreadLocal<Boolean> RESOLVING_MINOR_STAGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private CultivationService() {
    }

    public static Result<Void> attempt(LivingEntity entity, CultivationAttachment spirit, ResourceHolderAttachment resources, Holder<Aura> aura, FormulaContext context, BooleanSupplier conditionsMet) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.CULTIVATION)) {
            if (entity.level().isClientSide()) return Result.failure(Failures.SERVER_ONLY);
            Holder<RealmStage> target = next(aura, spirit);
            if (target == null) return Result.failure(CultivationFailure.NO_NEXT_REALM);
            return attempt(entity, spirit, resources, aura, target, context, conditionsMet);
        }
    }

    // Triggered abilities are dispatched only after the realm state has committed.
    private static Result<Void> attempt(LivingEntity entity, CultivationAttachment spirit, ResourceHolderAttachment resources, Holder<Aura> aura, Holder<RealmStage> stage, FormulaContext context, BooleanSupplier conditionsMet) {
        try (ProfilerScope _ = ServerProfiling.scope(MxtProfilerSources.CULTIVATION)) {
            RealmStage target = stage.value();
            if (!Objects.equals(target.aura(), aura))
                return Result.failure(CultivationFailure.WRONG_AURA);
            FormulaContext resourceContext = ResourceService.formulaContext(entity, aura.value().resource(), context);
            Threshold threshold = threshold(stage, resourceContext);
            if (threshold == null) return Result.failure(Failures.INVALID_FORMULA);
            if (spirit.cultivationProgress(aura) < threshold.breakthroughExp())
                return Result.failure(CultivationFailure.INSUFFICIENT_PROGRESS);
            boolean configured = meetsRequirements(entity, target, context);
            Result<Void> result = commit(entity, spirit, resources, aura, stage, resourceContext, threshold, () -> configured && conditionsMet.getAsBoolean());
            if (result instanceof Result.SuccessResult<?>) {
                if (entity instanceof ServerPlayer player)
                    MxtCriteriaTriggers.BREAKTHROUGH.get().trigger(player, HolderHelper.id(stage));
                target.breakthroughParticle().ifPresent(effect -> {
                    if (entity.level() instanceof ServerLevel level)
                        effect.send(level, entity.position().add(0.0D, entity.getBbHeight() * 0.5D, 0.0D));
                });
                target.successAction().execute(entity, context);
                // Sampled here so every tribulation phase is scaled by the current environment, not only the
                // phase that starts at breakthrough.
                target.tribulation().ifPresent(tribulation -> TribulationService.start(entity, entity.getData(MxtAttachments.TRIBULATION), tribulation, entity.level().getGameTime(), context));
                TriggerPublishing.publish(MxtTriggerSignals.BREAKTHROUGH, entity, context.with("breakthrough", 1.0D));
                // The new realm starts on its own first minor stage, which is itself an unlock threshold.
                MinorStageService.refresh(entity, aura, resourceContext);
            } else target.failAction().execute(entity, context);
            return result;
        }
    }

    private static Result<Void> commit(LivingEntity entity, CultivationAttachment spirit, ResourceHolderAttachment resources, @NotNull Holder<Aura> aura, @NotNull Holder<RealmStage> stage, FormulaContext context, Threshold threshold, BooleanSupplier conditionsMet) {
        RealmStage target = stage.value();
        double minimum = threshold.breakthroughExp();
        double progress = spirit.cultivationProgress(aura);
        if (progress < minimum) return Result.failure(CultivationFailure.INSUFFICIENT_PROGRESS);
        if (!conditionsMet.getAsBoolean()) return Result.failure(Failures.CONDITIONS);
        CostContext costContext = CostContext.of(entity, context, CostSources.BREAKTHROUGH);
        CostPayment plan = CostPayment.of(costContext);
        Optional<Failure> refusal = plan.price(target.breakthroughCosts());
        if (refusal.isPresent()) return Result.failure(refusal.get(), null);
        Pre event = new Pre(spirit, resources, stage, context, minimum, plan.resources());
        if (NeoForge.EVENT_BUS.post(event).isCanceled()) return Result.failure(Failures.CANCELLED);
        if (!event.getCosts().equals(event.getOriginalCosts())) {
            Optional<Failure> edited = plan.replaceResourceAmounts(event.getCosts());
            if (edited.isPresent()) return Result.failure(edited.get(), null);
        }
        Result<List<Debit>> payment = plan.pay();
        if (payment instanceof Result.FailureResult<List<Debit>>(Failure refused)) {
            // The payment already located its refusal, so re-wrap only the reason to avoid a second layer.
            return Result.failure(MessageFailure.reason(refused),
                    refused.resource().orElse(null));
        }
        spirit.setRealmStage(stage);
        spirit.setCultivationProgress(aura, 0.0D);
        NeoForge.EVENT_BUS.post(new Post(spirit, resources, stage, context, minimum,
                CostPayment.resources(payment.getData().orElse(List.of()))));
        return Result.success();
    }

    // The stage this chain climbs towards: the next rung when the body already stands in the chain, and the aura's
    // own first realm for a mortal. Every threshold - requirement, cap, conditions, auto flag and minor stages -
    // is read from this one stage, so a breakthrough is fully described by the stage it reaches.
    @Nullable
    private static Holder<RealmStage> next(@Nullable Holder<Aura> aura, CultivationAttachment spirit) {
        if (aura == null) return null;
        Holder<RealmStage> current = spirit.realmStage(aura);
        if (current != null) {
            // The validated chain answers one rung at a time in either direction. Without one - no server, or
            // before a world is loaded - the realm's own next_realm answers instead; a chain the walk refused does
            // not, because advancing along a line nobody validated is what the refusal is about.
            return MxtRegistryCaches.REALM_CHAIN.next(current).orElse(null);
        }
        return aura.value().firstRealm().filter(value -> Objects.equals(value.value().aura(), aura)).orElse(null);
    }

    public static double addProgress(LivingEntity entity, Holder<Aura> aura, double amount, FormulaContext context) {
        return addProgressForChain(entity, aura, amount, context);
    }

    public static double addProgressForChain(LivingEntity entity, Holder<Aura> aura, double amount, FormulaContext context) {
        amount = MiscUtil.positive(amount);
        if (amount <= 0.0D) return 0.0D;
        CultivationAttachment spirit = entity.getData(MxtAttachments.CULTIVATION);
        Holder<RealmStage> target = next(aura, spirit);
        if (aura == null) return 0.0D;
        FormulaContext resourceContext = ResourceService.formulaContext(entity, aura.value().resource(), context);
        double accepted = addProgress(spirit, aura, amount, target, resourceContext);
        // Crossing into a new minor stage is what unlocks that stage's abilities, so the record is refreshed with
        // the progress that moved it; nothing is rebuilt unless the record actually grew.
        if (accepted > 0.0D) MinorStageService.refresh(entity, aura, resourceContext);
        return accepted;
    }

    public static double addProgressForChain(CultivationAttachment spirit, Holder<Aura> aura, double amount, FormulaContext context) {
        amount = MiscUtil.positive(amount);
        if (amount <= 0.0D) return 0.0D;
        Holder<RealmStage> target = next(aura, spirit);
        return addProgress(spirit, aura, amount, target, context);
    }

    private static double terminalLimit(CultivationAttachment spirit, Holder<Aura> aura, FormulaContext context) {
        Holder<RealmStage> current = aura == null ? null : spirit.realmStage(aura);
        if (current == null || current.value().next().isPresent() || MxtRegistryCaches.REALM_CHAIN.getAuraByRealm(current).filter(aura::equals).isEmpty())
            return 0;
        return NeoForge.EVENT_BUS.post(new TerminalCultivationEvent(spirit, aura, current, context)).limit();
    }

    private static double maximum(CultivationAttachment spirit, Holder<Aura> aura, @Nullable Holder<RealmStage> target, FormulaContext context) {
        if (target == null) return terminalLimit(spirit, aura, context);
        Threshold threshold = threshold(target, context);
        return threshold == null ? Double.NaN : threshold.maxExperience();
    }

    private static double addProgress(CultivationAttachment spirit, Holder<Aura> aura, double amount, @Nullable Holder<RealmStage> target, FormulaContext context) {
        double maximum = maximum(spirit, aura, target, context);
        if (!Double.isFinite(maximum) || (target == null && (maximum <= 0 || maximum <= spirit.cultivationProgress(aura))))
            return 0.0D;
        double before = spirit.cultivationProgress(aura);
        if (before >= maximum - PROGRESS_EPSILON) {
            if (Double.compare(before, maximum) != 0) spirit.setCultivationProgress(aura, maximum);
            return 0.0D;
        }
        double accepted = Mth.clamp(amount, 0.0D, maximum - before);
        if (maximum - (before + accepted) <= PROGRESS_EPSILON) accepted = maximum - before;
        if (accepted > 0.0D) spirit.setCultivationProgress(aura, before + accepted);
        return accepted;
    }

    public static double remainingProgressForChain(CultivationAttachment spirit, Holder<Aura> aura, FormulaContext context) {
        Holder<RealmStage> target = next(aura, spirit);
        double maximum = maximum(spirit, aura, target, context);
        if (!Double.isFinite(maximum) || (target == null && maximum <= 0)) return 0.0D;
        double current = spirit.cultivationProgress(aura);
        double remaining = maximum - current;
        if (remaining >= 0.0D && remaining <= PROGRESS_EPSILON) {
            if (Double.compare(current, maximum) != 0) spirit.setCultivationProgress(aura, maximum);
            return 0.0D;
        }
        return remaining <= PROGRESS_EPSILON ? 0.0D : remaining;
    }

    // The current stage owns the segments. Their span comes from the successor or a terminal offer.
    public static double minorStage(Holder<Aura> aura, CultivationAttachment spirit, FormulaContext context) {
        Holder<RealmStage> current = spirit.realmStage(aura);
        if (current == null) return Double.NaN;
        Holder<RealmStage> target = next(aura, spirit);
        if (target == null) {
            double limit = terminalLimit(spirit, aura, context);
            return limit > 0 ? minorStageIndex(current.value().minorStages(), spirit.cultivationProgress(aura), limit) : Double.NaN;
        }
        return minorStage(current.value().minorStages(), target.value().breakthroughExp(),
                spirit.cultivationProgress(aura), context);
    }

    // Even cuts of the stage's own breakthrough requirement, for a caller holding one stage and no chain.
    public static double minorStage(RealmStage stage, double progress, FormulaContext context) {
        return minorStage(stage.minorStages(), stage.breakthroughExp(), progress, context);
    }

    // Progress banked past the requirement (up to max_experience) stays on the last segment, so the index never
    // runs off the declared names.
    private static double minorStage(int count, NumberProvider requirement, double progress, FormulaContext context) {
        if (count == 0 || !Double.isFinite(progress) || progress < 0.0D) return Double.NaN;
        if (RESOLVING_MINOR_STAGE.get()) return Double.NaN;
        RESOLVING_MINOR_STAGE.set(Boolean.TRUE);
        double total;
        try {
            total = requirement.evaluate(context);
        } finally {
            RESOLVING_MINOR_STAGE.set(Boolean.FALSE);
        }
        return minorStageIndex(count, progress, total);
    }

    public static double minorStageIndex(int count, double progress, double total) {
        if (count == 0 || !Double.isFinite(progress) || progress < 0.0D || MiscUtil.positive(total) <= 0.0D)
            return Double.NaN;
        double scaled = progress * count;
        return Math.min(count - 1, Math.floor(Double.isFinite(scaled) ? scaled / total : progress / total * count));
    }

    private static boolean meetsRequirements(LivingEntity entity, RealmStage target, FormulaContext context) {
        return target.breakthrough().test(entity, context)
                && RegistryCodecs.resolve(target.abilityRequirements(), entity.level().registryAccess(), SaturnResourceKeys.ABILITY)
                .allMatch(ability -> entity.getExistingData(SaturnAttachments.ABILITY_HOLDER).map(owned -> owned.has(ability)).orElse(false));
    }

    public static BreakthroughPreview preview(LivingEntity entity, Holder<Aura> aura, FormulaContext context) {
        CultivationAttachment spirit = entity.getExistingData(MxtAttachments.CULTIVATION).orElseGet(CultivationAttachment::new);
        Holder<RealmStage> current = spirit.realmStage(aura);
        Holder<RealmStage> target = next(aura, spirit);
        double progress = spirit.cultivationProgress(aura);
        FormulaContext resourceContext = ResourceService.formulaContext(entity, aura.value().resource(), context);
        Threshold threshold = target == null ? null : threshold(target, resourceContext);
        double terminal = target == null ? terminalLimit(spirit, aura, resourceContext) : 0;
        Double maximum = threshold == null ? null : threshold.maxExperience();
        if (terminal > 0) maximum = terminal;
        double minor = current == null ? Double.NaN : minorStageIndex(current.value().minorStages(), progress, threshold == null ? terminal : threshold.breakthroughExp());
        CostPayment bill = CostPayment.of(CostContext.of(entity, resourceContext, CostSources.BREAKTHROUGH));
        Optional<Failure> failure;
        if (entity.level().isClientSide()) failure = Optional.of(Failures.SERVER_ONLY);
        else if (target == null) failure = Optional.of(CultivationFailure.NO_NEXT_REALM);
        else if (threshold == null) failure = Optional.of(Failures.INVALID_FORMULA);
        else {
            Optional<Failure> pricing = bill.price(target.value().breakthroughCosts());
            if (progress < threshold.breakthroughExp()) failure = Optional.of(CultivationFailure.INSUFFICIENT_PROGRESS);
            else if (!meetsRequirements(entity, target.value(), context)) failure = Optional.of(Failures.CONDITIONS);
            else failure = pricing.or(bill::test);
        }
        return new BreakthroughPreview(current == null ? null : HolderHelper.id(current),
                target == null ? null : HolderHelper.id(target), progress,
                threshold == null ? null : threshold.breakthroughExp(), maximum,
                Double.isFinite(minor) ? (int) minor : null, Map.copyOf(bill.resources()), bill.beyondResources(), bill.quote(), failure);
    }

    public record BreakthroughPreview(@Nullable Identifier currentRealm, @Nullable Identifier nextRealm,
                                      double progress, @Nullable Double requiredProgress,
                                      @Nullable Double maximumProgress, @Nullable Integer minorStage,
                                      Map<Identifier, Double> resourceCosts, boolean hasOtherCosts,
                                      List<CostDisplay> costs, Optional<Failure> failure) {
    }

    // Read-only, shared by the automatic breakthrough tick and the information screen.
    public static BreakthroughStatus breakthroughStatusForChain(LivingEntity entity, Holder<Aura> aura, FormulaContext context) {
        CultivationAttachment spirit = entity.getData(MxtAttachments.CULTIVATION);
        Holder<RealmStage> target = next(aura, spirit);
        if (target == null) return BreakthroughStatus.UNAVAILABLE;
        Threshold threshold = threshold(target, ResourceService.formulaContext(entity, aura.value().resource(), context));
        if (threshold == null) return BreakthroughStatus.UNAVAILABLE;
        double progress = spirit.cultivationProgress(aura);
        boolean reached = progress + PROGRESS_EPSILON >= threshold.breakthroughExp();
        boolean conditions = reached && target.value().breakthrough().test(entity, context);
        return new BreakthroughStatus(reached, conditions, target.value().autoBreakthrough(), threshold.breakthroughExp(), threshold.maxExperience());
    }

    // Runtime trigger subscriptions are rebuilt separately and never stored in the attachment.
    public static Optional<CultivateConditions> pendingConditionsForChain(LivingEntity entity, Holder<Aura> aura) {
        Holder<RealmStage> target = next(aura, entity.getData(MxtAttachments.CULTIVATION));
        return target == null ? Optional.empty() : Optional.of(target.value().breakthrough());
    }

    // Administrative, validated through the server cache rather than by traversing the registry here.
    public static boolean setRealm(CultivationAttachment spirit, Holder<RealmStage> target) {
        Holder<Aura> aura = MxtRegistryCaches.REALM_CHAIN.chainOf(target).map(Chain::first).flatMap(MxtRegistryCaches.REALM_CHAIN::getAuraByRealm).orElse(null);
        if (aura == null) return false;
        spirit.setRealmStage(target);
        spirit.setCultivationProgress(aura, 0.0D);
        return true;
    }

    // The whole cost of reaching a stage is written on that stage: how much progress it takes and how much may be
    // banked while waiting. A mortal climbing to a chain's first realm reads the same two numbers there, so no
    // aura carries a breakthrough threshold of its own.
    private static Threshold threshold(Holder<RealmStage> target, FormulaContext context) {
        RealmStage stage = target.value();
        double breakthroughExp = stage.breakthroughExp().evaluate(context);
        double maxExperience = stage.maxExperience().evaluate(context);
        return validThreshold(breakthroughExp, maxExperience) ? new Threshold(breakthroughExp, maxExperience) : null;
    }

    public static boolean validThreshold(double breakthroughExp, double maxExperience) {
        return Double.isFinite(breakthroughExp) && Double.isFinite(maxExperience) && breakthroughExp >= 0.0D && maxExperience >= breakthroughExp;
    }

    private record Threshold(double breakthroughExp, double maxExperience) {
    }

    public record BreakthroughStatus(boolean reached, boolean conditionsMet, boolean automatic,
                                     double minimumExperience, double maximumExperience) {
        private static final BreakthroughStatus UNAVAILABLE = new BreakthroughStatus(false, false, false, 0.0D, 0.0D);
    }
}
