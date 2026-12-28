package com.iafenvoy.mxt.runtime.flight;

import com.iafenvoy.mxt.data.ability.type.FreeFlightAbilityType;
import com.iafenvoy.mxt.data.ability.type.FreeFlightAbilityType.FailurePolicy;
import com.iafenvoy.mxt.network.payload.FreeFlightS2CPayload;
import com.iafenvoy.mxt.runtime.flight.FreeFlightRules.Selection;
import com.iafenvoy.saturn.attachment.AbilityAttachment;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.util.formula.FormulaContext;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

public final class FreeFlightService {
    private static final Map<ServerPlayer, Session> SESSIONS = new WeakHashMap<>();
    static final int MAX_DESCENT_TICKS = 20 * 90;

    private FreeFlightService() {
    }

    public static void tick(ServerPlayer player) {
        Session session = SESSIONS.get(player);
        if (!eligible(player) || FreeFlightPermission.external(player)) {
            if (session != null) reset(player);
            return;
        }
        AbilityAttachment grants = player.getExistingData(SaturnAttachments.ABILITY_HOLDER).orElse(null);
        if (session == null && (grants == null || grants.sources().size() == 0) && LivingFlightService.existing(player) == null)
            return;
        FormulaContext context = FormulaContext.of(player);
        Selection selection = FreeFlightRules.select(player, context);
        if (session == null) {
            if (selection == null) return;
            session = new Session(player);
            SESSIONS.put(player, session);
        }
        if (session.level != player.level()) {
            reset(player);
            return;
        }
        if (session.descentUntil != 0) {
            if (player.onGround() || player.level().getGameTime() >= session.descentUntil) reset(player);
            else {
                if (!player.getAbilities().flying) {
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                }
                player.resetFallDistance();
                enforceDescent(player, session);
            }
            return;
        }
        if (selection == null || !LivingFlightService.permit(player, player.blockPosition())) {
            if (session.active != null && player.getAbilities().flying) fail(player, session);
            else reset(player);
            return;
        }
        FreeFlightPermission.update(player, true);
        if (session.active == null && player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        if (!player.getAbilities().flying) {
            session.active = null;
            if (player.onGround()) session.takeoffY = player.getY();
            return;
        }
        long now = player.level().getGameTime();
        if (!selection.equals(session.active) || now >= session.nextCharge) {
            if (!FreeFlightRules.pay(player, selection, context, false)) {
                fail(player, session);
                return;
            }
            session.active = selection;
            session.nextCharge = now + selection.type().fees().interval();
        }
        refreshMotion(player, session, context);
        enforceDescent(player, session);
    }

    public static boolean handleToggle(ServerPlayer player, boolean start) {
        if (!FreeFlightPermission.owns(player) || FreeFlightPermission.external(player)) return false;
        Session session = SESSIONS.get(player);
        if (session != null && session.descentUntil != 0) {
            player.onUpdateAbilities();
            return true;
        }
        if (!start) {
            if (session != null) session.active = null;
            player.getAbilities().flying = false;
            return true;
        }
        if (session != null && session.active != null && player.getAbilities().flying) return true;
        FormulaContext context = FormulaContext.of(player);
        Selection selection = eligible(player) && player.mayFly() ? FreeFlightRules.select(player, context) : null;
        if (session != null && selection != null && LivingFlightService.permit(player, player.blockPosition()) && Double.isFinite(session.takeoffY) && FreeFlightRules.pay(player, selection, context, true)) {
            session.active = selection;
            session.ceiling = Double.POSITIVE_INFINITY;
            session.descentReferenceY = player.getY();
            session.descentDebt = 0;
            session.nextCharge = player.level().getGameTime() + selection.type().fees().interval();
            player.getAbilities().flying = true;
            refreshMotion(player, session, context);
        }
        player.onUpdateAbilities();
        return true;
    }

    private static void refreshMotion(ServerPlayer player, Session session, FormulaContext formula) {
        FreeFlightMotion motion = evaluate(player, session.active, formula, session.takeoffY, session.surface, session.ceiling);
        session.ceiling = motion.ceiling();
        publish(player, session, motion);
    }

    static FreeFlightMotion evaluate(LivingEntity player, Selection selection, FormulaContext formula, double takeoffY, FreeFlightSurface surface, double previous) {
        FreeFlightAbilityType type = selection.type();
        FreeFlightAbilityType.Speeds speeds = type.speeds();
        double target = type.altitude().ceiling(player, takeoffY, () -> surface.sample(player));
        double ceiling = Double.isFinite(previous) ? Math.max(target, previous - 0.2) : target;
        double descent = perTick(speeds.descent().orElse(speeds.vertical()).evaluate(formula));
        return new FreeFlightMotion(perTick(speeds.horizontal().evaluate(formula)),
                perTick(speeds.ascent().orElse(speeds.vertical()).evaluate(formula)), descent, finite(speeds.sprint().evaluate(formula), 8),
                perTick(speeds.maximum().evaluate(formula)), ceiling, type.softLimit(), 0, type.allowHover() ? 0 : Math.min(descent, 0.05));
    }

    private static double perTick(double speed) {
        return finite(speed, 64) / 20;
    }

    private static double finite(double value, double maximum) {
        return Double.isFinite(value) ? Math.clamp(value, 0, maximum) : 0;
    }

    private static void fail(ServerPlayer player, Session session) {
        FreeFlightAbilityType type = session.active.type();
        if (type.failurePolicy() != FailurePolicy.SAFE_DESCENT || player.onGround()) {
            if (type.failurePolicy() == FailurePolicy.IMMEDIATE) {
                Vec3 movement = player.getDeltaMovement();
                if (movement.y > 0 || player.getKnownMovement().y > 0) {
                    player.setDeltaMovement(movement.x, 0, movement.z);
                    player.connection.send(new ClientboundSetEntityMotionPacket(player));
                }
            }
            reset(player);
            return;
        }
        session.descentUntil = player.level().getGameTime() + MAX_DESCENT_TICKS;
        session.descentReferenceY = player.getY();
        session.descentDebt = 0;
        publish(player, session, descent(type));
    }

    static FreeFlightMotion descent(FreeFlightAbilityType type) {
        double descent = perTick(type.descentSpeedOnFailure());
        return new FreeFlightMotion(0.15, 0, descent, 1, 0.15, Double.POSITIVE_INFINITY, 0, descent, 0);
    }

    private static void enforceDescent(ServerPlayer player, Session session) {
        // A stalled client can miss several server ticks without disobeying the descent limit.
        if (!session.receivedPosition) return;
        session.receivedPosition = false;
        double y = player.getY();
        double movedDown = session.descentReferenceY - y;
        session.descentReferenceY = y;
        double required = session.motion.minimumDescent(y);
        Input input = player.getLastClientInput();
        if (!input.forward() && !input.backward() && !input.left() && !input.right() && !input.jump() && !input.shift())
            required = Math.max(required, session.motion.idleDescent());
        if (required <= 0.005 || player.onGround() || player.isInPostImpulseGraceTime()) {
            session.descentDebt = 0;
            return;
        }
        session.descentDebt = Math.max(0, session.descentDebt + required - movedDown);
        if (session.descentDebt > 2.0) reset(player);
    }

    public static void logout(ServerPlayer player) {
        SESSIONS.remove(player);
        if (!FreeFlightPermission.owns(player)) return;
        FreeFlightPermission.update(player, false);
        if (!player.mayFly()) player.getAbilities().flying = false;
    }

    public static void reset(ServerPlayer player) {
        Session session = SESSIONS.remove(player);
        boolean owned = FreeFlightPermission.owns(player);
        FreeFlightPermission.update(player, false);
        if (owned && !player.mayFly() && player.getAbilities().flying) {
            player.getAbilities().flying = false;
            player.onUpdateAbilities();
        }
        if (session != null && session.motion != FreeFlightMotion.INACTIVE)
            PacketDistributor.sendToPlayer(player, new FreeFlightS2CPayload(FreeFlightMotion.INACTIVE));
    }

    public static FreeFlightMotion motion(ServerPlayer player) {
        Session session = SESSIONS.get(player);
        return session != null && (session.active != null || session.descentUntil != 0) && player.getAbilities().flying
                && eligible(player) && !FreeFlightPermission.external(player) ? session.motion : FreeFlightMotion.INACTIVE;
    }

    public static boolean acceptMovement(ServerPlayer player, Vec3 target) {
        FreeFlightMotion motion = motion(player);
        if (motion == FreeFlightMotion.INACTIVE || player.isInPostImpulseGraceTime()) return true;
        Session session = SESSIONS.get(player);
        long now = player.level().getGameTime();
        double horizontal = motion.horizontalLimit(player.isSprinting());
        double ascent = motion.ascentLimit(player.getY());
        Vec3 delta = target.subtract(player.position());
        if (now != session.movementTick) {
            long elapsed = Math.clamp(now - session.movementTick, 1, 3);
            session.horizontalBudget = Math.min((horizontal + 0.04) * 3, session.horizontalBudget + (horizontal + 0.04) * elapsed);
            session.ascentBudget = Math.min((ascent + 0.04) * 3, session.ascentBudget + (ascent + 0.04) * elapsed);
            session.movementTick = now;
        }
        double horizontalUsed = delta.horizontalDistance();
        double ascentUsed = Math.max(0, delta.y);
        if (horizontalUsed > session.horizontalBudget || ascentUsed > session.ascentBudget || ascentUsed > 0.04 && target.y > Math.max(player.getY(), motion.ceiling()) + 0.1)
            return false;
        session.receivedPosition = true;
        session.horizontalBudget -= horizontalUsed;
        session.ascentBudget -= ascentUsed;
        return true;
    }

    private static void publish(ServerPlayer player, Session session, FreeFlightMotion motion) {
        if (session.motion.equals(motion)) return;
        session.motion = motion;
        PacketDistributor.sendToPlayer(player, new FreeFlightS2CPayload(motion));
    }

    static boolean eligible(LivingEntity player) {
        return player.isAlive() && !player.isPassenger() && !player.isFallFlying() && !player.isSwimming();
    }

    static Session session(ServerPlayer player) {
        return SESSIONS.get(player);
    }

    static final class Session {
        final ServerLevel level;
        final FreeFlightSurface surface = new FreeFlightSurface();
        Selection active;
        double takeoffY;
        boolean receivedPosition;
        double descentReferenceY;
        double descentDebt;
        double ceiling;
        long nextCharge;
        long descentUntil;
        long movementTick = -100;
        double horizontalBudget;
        double ascentBudget;
        FreeFlightMotion motion = FreeFlightMotion.INACTIVE;

        Session(ServerPlayer player) {
            this.level = player.level();
            this.takeoffY = player.onGround() ? player.getY() : Double.NaN;
            this.descentReferenceY = player.getY();
        }
    }
}

