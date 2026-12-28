package com.iafenvoy.mxt.api;

import com.iafenvoy.mxt.data.Tribulation;
import com.iafenvoy.mxt.data.cultivation.Technique;
import com.iafenvoy.mxt.registry.MxtDatapackRegistries;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.registry.cache.MxtRegistryCaches;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.data.condition.EntityCondition;
import com.iafenvoy.saturn.data.cost.Cost;
import com.mojang.datafixers.util.Either;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * An aura's validated realm chain on a fixed, cumulative experience scale for entity-free simulation.
 */
public interface CultivationChain {
    /**
     * Returns the shared read-only index for this registry generation. Reacquire after registry reload.
     * Returns empty for an unknown or unindexed aura, non-constant experience providers, or invalid thresholds.
     * No formulas, conditions, costs, actions or tribulations are executed.
     */
    static Optional<CultivationChain> find(HolderLookup.Provider registries, Identifier auraId) {
        return inspect(registries, auraId).chain();
    }

    /**
     * Like find, with an explicit reason if the cumulative scale cannot be constructed. Call on the server thread.
     */
    static Lookup inspect(HolderLookup.Provider registries, Identifier auraId) {
        return MxtDatapackRegistries.holder(registries, MxtResourceKeys.AURA, auraId).map(MxtRegistryCaches.REALM_CHAIN::experience).orElseGet(() -> Lookup.failed(Failure.UNKNOWN_AURA));
    }

    /**
     * Focus belongs to a technique. An unknown technique or one without a focus has no group.
     */
    static Optional<Identifier> focusGroup(HolderLookup.Provider registries, Identifier techniqueId) {
        return MxtDatapackRegistries.holder(registries, MxtResourceKeys.TECHNIQUE, techniqueId).flatMap(holder -> holder.value().focus()).map(Technique.Focus::group);
    }

    /**
     * The stable registry ID, including after invalidation.
     */
    Identifier auraId();

    /**
     * False after cache clearing or rebuilding. Discard any retained descriptors and reacquire the snapshot.
     */
    boolean isCurrent();

    /**
     * Returns the immediate successor, or empty for an unknown stage, the tail or a stale snapshot.
     */
    default Optional<Stage> next(Identifier id) {
        return this.stage(id).filter(s -> s.index() + 1 < this.stages().size()).map(s -> this.stages().get(s.index() + 1));
    }

    /**
     * Returns the immediate predecessor, or empty for an unknown stage, the head or a stale snapshot.
     */
    default Optional<Stage> previous(Identifier id) {
        return this.stage(id).filter(s -> s.index() > 0).map(s -> this.stages().get(s.index() - 1));
    }

    /**
     * Fraction of the next entry threshold reached, or empty for invalid experience, a stale snapshot or the tail.
     */
    default OptionalDouble progressRatio(double totalExperience) {
        return this.position(totalExperience).flatMap(p -> this.next(p.stage().id()).map(n -> OptionalDouble.of(Math.min(1, p.progress() / n.requiredProgress())))).orElseGet(OptionalDouble::empty);
    }

    /**
     * Read-only descriptors for entry into the named target, never executed by this API.
     */
    Optional<Requirements> requirements(Identifier targetId);

    /**
     * Checks segment experience and static prerequisites only. Does not attempt a breakthrough.
     */
    Assessment assess(Identifier targetId, double segmentProgress);

    /**
     * Reasons the realm ladder cannot be mapped to a fixed experience scale.
     */
    enum Failure {UNKNOWN_AURA, NO_FIRST_REALM, UNINDEXED_CHAIN, AURA_MISMATCH, DYNAMIC_THRESHOLD, INVALID_THRESHOLD}

    /**
     * ELIGIBLE means static requirements pass only. REQUIRES_CONTEXT leaves non-static gates undecided.
     */
    enum Assessment {STALE, UNKNOWN_STAGE, INVALID_PROGRESS, INSUFFICIENT_PROGRESS, BLOCKED, REQUIRES_CONTEXT, ELIGIBLE}

    /**
     * Exactly one of chain and failure is present.
     */
    record Lookup(Optional<CultivationChain> chain, Optional<Failure> failure) {
        public static Lookup failed(Failure reason) {
            return new Lookup(Optional.empty(), Optional.of(reason));
        }

        public Lookup {
            if (chain.isPresent() == failure.isPresent())
                throw new IllegalArgumentException("Expected chain or failure");
        }
    }

    /**
     * Entry descriptors from the same registry generation as the snapshot. Treat nested definitions as read-only.
     */
    record Requirements(List<EntityCondition> conditions, List<Either<Holder<Ability>, TagKey<Ability>>> abilities,
                        List<Cost> costs, Optional<Holder<Tribulation>> tribulation) {
        public Requirements {
            conditions = List.copyOf(conditions);
            abilities = List.copyOf(abilities);
            costs = List.copyOf(costs);
        }
    }

    /**
     * Realm definitions in ascending chain order, with the aura's first realm at index zero.
     */
    List<Stage> stages();

    /**
     * Finds a stage by its registry ID.
     */
    default Optional<Stage> stage(Identifier id) {
        return this.stages().stream().filter(stage -> stage.id().equals(id)).findFirst();
    }

    /**
     * Locates finite, nonnegative cumulative experience. Exact entry thresholds belong to the newly reached stage.
     * When several stages share an entry threshold, the last of them wins.
     */
    Optional<Position> position(double totalExperience);

    /**
     * Adds finite positive experience up to the caller's inclusive ceiling. Keeps the original total when it
     * already meets the ceiling or any input is negative or non-finite. The caller supplies a ceiling reflecting
     * eligibility, breakthrough decisions and any rounding used by its ledger.
     */
    double advance(double totalExperience, double gain, double ceiling);

    /**
     * Entry data authored on this realm. {@code baseExperience} is cumulative from zero at the first realm;
     * {@code requiredProgress} and {@code maximumProgress} describe the segment used to enter this realm, even
     * for the first realm. Read the next stage for the requirement and banking cap while in this one.
     * Costs are an unmodifiable list of configured descriptors.
     */
    record Stage(Identifier id, int index, double baseExperience, double requiredProgress, double maximumProgress,
                 int minorStages, boolean autoBreakthrough, List<Cost> costs, Optional<Identifier> tribulation) {
        public Stage {
            costs = List.copyOf(costs);
        }
    }

    /**
     * Segment progress and a zero-based minor stage, if the current realm has a segment to subdivide.
     */
    record Position(Stage stage, double progress, OptionalInt minorStage) {
    }
}
