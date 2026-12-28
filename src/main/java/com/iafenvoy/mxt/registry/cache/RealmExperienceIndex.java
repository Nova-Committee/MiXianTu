package com.iafenvoy.mxt.registry.cache;

import com.iafenvoy.mxt.api.CultivationChain;
import com.iafenvoy.mxt.data.aura.Aura;
import com.iafenvoy.mxt.data.cultivation.RealmStage;
import com.iafenvoy.mxt.runtime.cultivation.CultivationService;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.condition.builtin.entity.meta.ConstantCondition;
import com.iafenvoy.saturn.util.HolderHelper;
import com.iafenvoy.saturn.util.chain.Chain;
import com.iafenvoy.saturn.util.formula.number.Constant;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;

import java.util.*;

/**
 * Fixed cumulative thresholds for one aura. Owned and invalidated by RealmChainCache.
 */
final class RealmExperienceIndex implements CultivationChain {
    private final Identifier auraId;
    private final long generation;
    private final List<Stage> stages;
    private final Map<Identifier, Stage> byId = new HashMap<>();
    private final List<Holder<RealmStage>> realms;
    private final RealmChainCache owner;

    private RealmExperienceIndex(RealmChainCache owner, Identifier auraId, List<Stage> stages, List<Holder<RealmStage>> realms) {
        this.owner = owner;
        this.generation = owner.generation();
        this.auraId = auraId;
        this.stages = List.copyOf(stages);
        this.realms = realms;
        for (Stage stage : stages) this.byId.put(stage.id(), stage);
    }

    static Lookup build(RealmChainCache owner, Holder<Aura> aura, Chain<RealmStage> chain) {
        if (chain == null) return Lookup.failed(Failure.UNINDEXED_CHAIN);
        int start = aura.value().firstRealm().map(chain::indexOf).orElse(-1);
        if (start < 0) return Lookup.failed(Failure.UNINDEXED_CHAIN);
        List<Holder<RealmStage>> realms = chain.nodes().subList(start, chain.size());
        List<Stage> stages = new ArrayList<>(chain.size() - start);
        double base = 0.0D;
        for (Holder<RealmStage> holder : realms) {
            RealmStage realm = holder.value();
            if (!aura.equals(realm.aura())) return Lookup.failed(Failure.AURA_MISMATCH);
            if (!(realm.breakthroughExp() instanceof Constant(double required))
                    || !(realm.maxExperience() instanceof Constant(double maximum)))
                return Lookup.failed(Failure.DYNAMIC_THRESHOLD);
            if (!CultivationService.validThreshold(required, maximum)) return Lookup.failed(Failure.INVALID_THRESHOLD);
            if (!stages.isEmpty()) {
                double next = base + required;
                if (!Double.isFinite(next) || required > 0 && next == base)
                    return Lookup.failed(Failure.INVALID_THRESHOLD);
                base = next;
            }
            stages.add(new Stage(HolderHelper.id(holder), stages.size(), base, required, maximum, realm.minorStages(), realm.autoBreakthrough(), realm.breakthroughCosts(), realm.tribulation().flatMap(HolderHelper::idOptional)));
        }
        return new Lookup(Optional.of(new RealmExperienceIndex(owner, HolderHelper.id(aura), stages, realms)), Optional.empty());
    }

    @Override
    public Identifier auraId() {
        return this.auraId;
    }

    @Override
    public boolean isCurrent() {
        return this.generation == this.owner.generation();
    }

    @Override
    public Optional<Stage> stage(Identifier id) {
        return this.isCurrent() ? Optional.ofNullable(this.byId.get(id)) : Optional.empty();
    }

    @Override
    public Optional<Requirements> requirements(Identifier targetId) {
        return this.stage(targetId).map(stage -> {
            RealmStage realm = this.realms.get(stage.index()).value();
            return new Requirements(realm.breakthrough().conditions(), realm.abilityRequirements(), realm.breakthroughCosts(), realm.tribulation());
        });
    }

    @Override
    public Assessment assess(Identifier targetId, double segmentProgress) {
        if (!this.isCurrent()) return Assessment.STALE;
        Stage target = this.byId.get(targetId);
        if (target == null) return Assessment.UNKNOWN_STAGE;
        if (!validExperience(segmentProgress)) return Assessment.INVALID_PROGRESS;
        if (segmentProgress < target.requiredProgress()) return Assessment.INSUFFICIENT_PROGRESS;
        RealmStage entry = this.realms.get(target.index()).value();
        boolean dynamic = !entry.abilityRequirements().isEmpty() || !entry.breakthroughCosts().isEmpty() || entry.tribulation().isPresent();
        for (EntityCondition condition : entry.breakthrough().conditions()) {
            if (condition instanceof ConstantCondition(boolean value)) {
                if (!value) return Assessment.BLOCKED;
            } else dynamic = true;
        }
        return dynamic ? Assessment.REQUIRES_CONTEXT : Assessment.ELIGIBLE;
    }

    @Override
    public List<Stage> stages() {
        return this.isCurrent() ? this.stages : List.of();
    }

    @Override
    public Optional<Position> position(double totalExperience) {
        if (!this.isCurrent() || !validExperience(totalExperience)) return Optional.empty();
        int index = 0, end = this.stages.size();
        while (index + 1 < end) {
            int middle = (index + end) >>> 1;
            if (this.stages.get(middle).baseExperience() <= totalExperience) index = middle;
            else end = middle;
        }
        Stage current = this.stages.get(index);
        double progress = totalExperience - current.baseExperience();
        OptionalInt minor = OptionalInt.empty();
        if (index + 1 < this.stages.size()) {
            double required = this.stages.get(index + 1).requiredProgress();
            double segment = CultivationService.minorStageIndex(current.minorStages(), progress, required);
            if (Double.isFinite(segment)) minor = OptionalInt.of((int) segment);
        }
        return Optional.of(new Position(current, progress, minor));
    }

    @Override
    public double advance(double totalExperience, double gain, double ceiling) {
        if (!this.isCurrent() || !validExperience(totalExperience) || !validExperience(gain) || !validExperience(ceiling) || gain == 0.0D || totalExperience >= ceiling)
            return totalExperience;
        return Math.min(ceiling, totalExperience + gain);
    }

    private static boolean validExperience(double experience) {
        return Double.isFinite(experience) && experience >= 0.0D;
    }
}
