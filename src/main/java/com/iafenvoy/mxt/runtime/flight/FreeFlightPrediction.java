package com.iafenvoy.mxt.runtime.flight;

import net.minecraft.world.entity.player.Player;

import java.lang.ref.WeakReference;

public final class FreeFlightPrediction {
    private static WeakReference<Player> player = new WeakReference<>(null);
    private static WeakReference<Player> impulsePlayer = new WeakReference<>(null);
    private static int impulseUntil;
    private static FreeFlightMotion motion = FreeFlightMotion.INACTIVE;

    private FreeFlightPrediction() {
    }

    public static void receive(Player target, FreeFlightMotion value) {
        player = new WeakReference<>(target);
        motion = FreeFlightMotion.INACTIVE.equals(value) ? FreeFlightMotion.INACTIVE : value;
    }

    public static void impulse(Player target) {
        impulsePlayer = new WeakReference<>(target);
        impulseUntil = target.tickCount + 10;
    }

    public static boolean hasImpulse(Player target) {
        return impulsePlayer.get() == target && target.tickCount < impulseUntil;
    }

    public static FreeFlightMotion motion(Player target) {
        return player.get() == target && target.getAbilities().flying && !target.isPassenger()
                && !target.isFallFlying() && !target.isSwimming() && !FreeFlightPermission.external(target)
                ? motion : FreeFlightMotion.INACTIVE;
    }
}
