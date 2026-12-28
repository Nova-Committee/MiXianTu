package com.iafenvoy.mxt.api;

import com.iafenvoy.mxt.data.ability.type.FreeFlightAbilityType;
import com.iafenvoy.mxt.runtime.flight.FreeFlightMotion;
import com.iafenvoy.mxt.runtime.flight.LivingFlightService;
import com.iafenvoy.saturn.data.cost.Cost;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Server-thread free flight rules. Players retain their own input controller.
 * Non-player controllers own navigation, collision checks, gravity and movement.
 * Use one stable controller id per integration and release it when navigation stops.
 */
public interface FreeFlight {
    enum Phase {IDLE, FLYING, DESCENDING}

    enum Reason {
        OK, SERVER_ONLY, INELIGIBLE, EXTERNAL_FLIGHT, PLAYER_CONTROLLED, BUSY, NOT_STARTED,
        NO_ABILITY, CONDITIONS, FORBIDDEN, UNSUPPORTED_ALTITUDE, INSUFFICIENT_COST, LANDING
    }

    /**
     * Current definition and all sources granting the winning ability. Re-query after reload.
     */
    record Profile(Identifier ability, Set<Identifier> sources, FreeFlightAbilityType type, List<Cost> costs) {
        public Profile {
            sources = Set.copyOf(sources);
            costs = List.copyOf(costs);
        }
    }

    /**
     * Motion is in blocks per tick, ceiling is absolute Y. IDLE may include a takeoff preview.
     */
    record Result(Phase phase, Reason reason, Optional<Profile> profile, FreeFlightMotion motion) {
        /**
         * Includes controlled descent. Only the controlling caller may apply the returned motion.
         */
        public boolean flying() {
            return this.phase != Phase.IDLE;
        }
    }

    /**
     * Resolve eligibility and motion without pricing or changing state.
     */
    static Result inspect(LivingEntity entity) {
        return LivingFlightService.query(entity, false);
    }

    /**
     * Simulate takeoff plus first interval, or the next upkeep when already flying.
     */
    static Result preflight(LivingEntity entity) {
        return LivingFlightService.query(entity, true);
    }

    /**
     * Check regional permission only. Also check eligibility using inspect or tick.
     */
    static boolean permit(LivingEntity entity, BlockPos position) {
        return LivingFlightService.permit(entity, position);
    }

    /**
     * Grant a registered free-flight ability for the lifetime of this loaded entity.
     */
    static boolean grant(LivingEntity entity, Identifier ability, Identifier source) {
        return LivingFlightService.grant(entity, ability, source);
    }

    /**
     * Remove only the temporary grant from this source. Re-evaluated on the next tick.
     */
    static boolean revoke(LivingEntity entity, Identifier ability, Identifier source) {
        return LivingFlightService.revoke(entity, ability, source);
    }

    /**
     * Acquire control and settle takeoff atomically. Repeated starts act as tick.
     */
    static Result start(LivingEntity entity, Identifier controller) {
        return LivingFlightService.control(entity, controller, LivingFlightService.Action.START);
    }

    /**
     * Call before each movement, including hover. Apply motion.constrain to the desired step.
     */
    static Result tick(LivingEntity entity, Identifier controller) {
        return LivingFlightService.control(entity, controller, LivingFlightService.Action.TICK);
    }

    /**
     * Begin bounded descent. Continue ticking until IDLE, including after touchdown.
     */
    static Result land(LivingEntity entity, Identifier controller) {
        return LivingFlightService.control(entity, controller, LivingFlightService.Action.LAND);
    }

    /**
     * Immediately relinquish control and discard session state, preserving grants.
     */
    static Result release(LivingEntity entity, Identifier controller) {
        return LivingFlightService.control(entity, controller, LivingFlightService.Action.RELEASE);
    }
}
