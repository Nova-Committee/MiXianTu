package com.iafenvoy.mxt.runtime.flight;

import com.iafenvoy.mxt.api.FreeFlight.Phase;
import com.iafenvoy.mxt.api.FreeFlight.Profile;
import com.iafenvoy.mxt.api.FreeFlight.Reason;
import com.iafenvoy.mxt.api.FreeFlight.Result;
import com.iafenvoy.mxt.data.ability.type.FreeFlightAbilityType;
import com.iafenvoy.mxt.data.ability.type.FreeFlightAbilityType.FailurePolicy;
import com.iafenvoy.mxt.event.CollectConsumptionEvent;
import com.iafenvoy.mxt.event.FreeFlightPermissionEvent;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.runtime.flight.FreeFlightRules.Selection;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.util.SourceLedger;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;

import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class LivingFlightService {
    public enum Action {START, TICK, LAND, RELEASE}

    public static final class State {
        final SourceLedger<Identifier> temporary = new SourceLedger<>();
        private Session session;
        private boolean settling;
    }

    private static final class Session {
        final Identifier controller;
        final double takeoffY;
        final FreeFlightSurface surface = new FreeFlightSurface();
        Selection active;
        FreeFlightMotion motion = FreeFlightMotion.INACTIVE;
        long nextCharge;
        long descentUntil;
        Reason failure;

        Session(Identifier controller, double takeoffY) {
            this.controller = controller;
            this.takeoffY = takeoffY;
        }
    }

    private LivingFlightService() {
    }

    public static void collectConsumption(CollectConsumptionEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity instanceof ServerPlayer player) {
            FreeFlightService.Session session = FreeFlightService.session(player);
            if (session != null && session.active != null && session.descentUntil == 0 && player.getAbilities().flying)
                FreeFlightRules.quote(event, session.active);
        } else {
            State state = existing(entity);
            if (state != null && state.session != null && state.session.descentUntil == 0 && state.session.active != null)
                FreeFlightRules.quote(event, state.session.active);
        }
    }

    static State existing(LivingEntity entity) {
        return entity.getExistingData(MxtAttachments.FREE_FLIGHT).orElse(null);
    }

    private static boolean server(LivingEntity entity) {
        return entity.level() instanceof ServerLevel level && level.getServer().isSameThread();
    }

    public static boolean permit(LivingEntity entity, BlockPos position) {
        return server(entity) && !NeoForge.EVENT_BUS.post(new FreeFlightPermissionEvent(entity, position)).isCanceled();
    }

    public static boolean grant(LivingEntity entity, Identifier ability, Identifier source) {
        if (!server(entity) || !entity.isAlive()) return false;
        Optional<Holder.Reference<Ability>> holder = entity.registryAccess().lookupOrThrow(SaturnResourceKeys.ABILITY).get(ability);
        return holder.isPresent() && holder.get().value().type() instanceof FreeFlightAbilityType && entity.getData(MxtAttachments.FREE_FLIGHT).temporary.grant(ability, source);
    }

    public static boolean revoke(LivingEntity entity, Identifier ability, Identifier source) {
        if (!server(entity)) return false;
        State state = existing(entity);
        return state != null && state.temporary.revoke(ability, source);
    }

    private static Reason eligibility(LivingEntity entity, Selection selection) {
        if (!FreeFlightService.eligible(entity)) return Reason.INELIGIBLE;
        if (entity instanceof Player player && FreeFlightPermission.external(player)) return Reason.EXTERNAL_FLIGHT;
        if (selection == null) {
            State state = existing(entity);
            if (state != null && state.temporary.size() > 0) {
                Registry<Ability> registry = entity.registryAccess().lookupOrThrow(SaturnResourceKeys.ABILITY);
                for (Identifier id : state.temporary.keys())
                    if (registry.get(id).isPresent()) return Reason.CONDITIONS;
            }
            AbilityAttachment grants = entity.getExistingData(SaturnAttachments.ABILITY_HOLDER).orElse(null);
            if (grants != null)
                for (Holder<Ability> holder : grants.sources().keys())
                    if (holder.value().type() instanceof FreeFlightAbilityType) return Reason.CONDITIONS;
            return Reason.NO_ABILITY;
        }
        return permit(entity, entity.blockPosition()) ? Reason.OK : Reason.FORBIDDEN;
    }

    public static Result query(LivingEntity entity, boolean simulate) {
        if (!server(entity)) return idle(Reason.SERVER_ONLY);
        State state = existing(entity);
        Session session = state == null ? null : state.session;
        if (session != null && session.descentUntil != 0) return snapshot(entity, session);
        FreeFlightService.Session player = entity instanceof ServerPlayer p ? FreeFlightService.session(p) : null;
        if (player != null && player.descentUntil != 0)
            return result(entity, player.active, player.motion, Phase.DESCENDING, Reason.LANDING);
        if (state == null && player == null && !entity.hasData(SaturnAttachments.ABILITY_HOLDER))
            return idle(eligibility(entity, null));
        FormulaContext formula = FormulaContext.of(entity);
        Selection selection = FreeFlightRules.select(entity, formula);
        Reason reason = eligibility(entity, selection);
        boolean active = session != null || player != null && player.active != null;
        Phase phase = active ? Phase.FLYING : Phase.IDLE;
        if (selection == null) return idle(reason);
        double y = session != null ? session.takeoffY : player != null ? player.takeoffY : entity.getY();
        if (entity instanceof ServerPlayer && !active && (player == null && !entity.onGround() || !Double.isFinite(y)) && reason == Reason.OK)
            reason = Reason.INELIGIBLE;
        FreeFlightMotion motion = session != null && selection.equals(session.active) ? session.motion
                : player != null && selection.equals(player.active) ? player.motion
                : FreeFlightService.evaluate(entity, selection, formula, y, new FreeFlightSurface(), Double.POSITIVE_INFINITY);
        if (reason == Reason.OK && Double.isNaN(motion.ceiling())) reason = Reason.UNSUPPORTED_ALTITUDE;
        if (reason == Reason.OK && simulate && !FreeFlightRules.payment(entity, selection, formula, !active, true))
            reason = Reason.INSUFFICIENT_COST;
        return result(entity, selection, motion, phase, reason);
    }

    public static Result control(LivingEntity entity, Identifier controller, Action action) {
        Objects.requireNonNull(controller);
        if (!server(entity)) return idle(Reason.SERVER_ONLY);
        if (entity instanceof Player) return idle(Reason.PLAYER_CONTROLLED);
        State state = action == Action.START ? entity.getData(MxtAttachments.FREE_FLIGHT) : existing(entity);
        if (state == null) return idle(Reason.NOT_STARTED);
        Session session = state.session;
        if (state.settling || session != null && !controller.equals(session.controller)) return idle(Reason.BUSY);
        if (session == null && action != Action.START) return idle(Reason.NOT_STARTED);
        if (action == Action.RELEASE) return clear(state, Reason.OK);
        if (!FreeFlightService.eligible(entity)) return clear(state, Reason.INELIGIBLE);
        state.settling = true;
        try {
            long now = entity.level().getGameTime();
            if (session != null && session.descentUntil != 0) {
                if (entity.onGround() || now >= session.descentUntil) return clear(state, Reason.OK);
                entity.resetFallDistance();
                return snapshot(entity, session);
            }
            if (action == Action.LAND) return fail(entity, state, Reason.LANDING, now);
            FormulaContext formula = FormulaContext.of(entity);
            Selection selected = FreeFlightRules.select(entity, formula);
            Reason reason = eligibility(entity, selected);
            if (reason != Reason.OK) return fail(entity, state, reason, now);
            boolean starting = session == null;
            if (starting) session = new Session(controller, entity.getY());
            FreeFlightMotion motion = FreeFlightService.evaluate(entity, selected, formula,
                    session.takeoffY, session.surface, session.motion.ceiling());
            if (Double.isNaN(motion.ceiling())) return fail(entity, state, Reason.UNSUPPORTED_ALTITUDE, now);
            if (!selected.equals(session.active) || now >= session.nextCharge) {
                if (!FreeFlightRules.pay(entity, selected, formula, starting))
                    return fail(entity, state, Reason.INSUFFICIENT_COST, now);
                session.nextCharge = now + selected.type().fees().interval();
            }
            session.active = selected;
            session.motion = motion;
            state.session = session;
            entity.resetFallDistance();
            return snapshot(entity, session);
        } finally {
            state.settling = false;
        }
    }

    private static Result fail(LivingEntity entity, State state, Reason reason, long now) {
        Session session = state.session;
        if (session == null || entity.onGround()) return clear(state, reason);
        FreeFlightAbilityType type = session.active.type();
        if (reason != Reason.LANDING && type.failurePolicy() != FailurePolicy.SAFE_DESCENT) {
            if (type.failurePolicy() == FailurePolicy.IMMEDIATE && entity.getDeltaMovement().y > 0)
                entity.setDeltaMovement(entity.getDeltaMovement().multiply(1, 0, 1));
            return clear(state, reason);
        }
        session.descentUntil = now + FreeFlightService.MAX_DESCENT_TICKS;
        session.motion = FreeFlightService.descent(type);
        session.failure = reason;
        entity.resetFallDistance();
        return snapshot(entity, session);
    }

    private static Result snapshot(LivingEntity entity, Session session) {
        return session.descentUntil == 0
                ? result(entity, session.active, session.motion, Phase.FLYING, Reason.OK)
                : result(entity, session.active, session.motion, Phase.DESCENDING, session.failure);
    }

    private static Result result(LivingEntity entity, Selection selection, FreeFlightMotion motion, Phase phase, Reason reason) {
        Set<Identifier> sources = new HashSet<>();
        AbilityAttachment grants = entity.getExistingData(SaturnAttachments.ABILITY_HOLDER).orElse(null);
        if (grants != null)
            for (Holder<Ability> holder : grants.sources().keys())
                if (holder.is(selection.key())) sources.addAll(grants.sources().of(holder));
        State state = existing(entity);
        if (state != null) sources.addAll(state.temporary.of(selection.key().identifier()));
        Profile profile = new Profile(selection.key().identifier(), sources, selection.type(), selection.ability().costs());
        return new Result(phase, reason, Optional.of(profile), motion);
    }

    private static Result clear(State state, Reason reason) {
        state.session = null;
        return idle(reason);
    }

    private static Result idle(Reason reason) {
        return new Result(Phase.IDLE, reason, Optional.empty(), FreeFlightMotion.INACTIVE);
    }
}
