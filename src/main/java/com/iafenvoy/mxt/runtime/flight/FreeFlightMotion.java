package com.iafenvoy.mxt.runtime.flight;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.phys.Vec3;

public record FreeFlightMotion(double horizontal, double ascent, double descent, double sprint, double maximum,
                               double ceiling, double softLimit, double forcedDescent, double idleDescent) {
    public static final FreeFlightMotion INACTIVE = new FreeFlightMotion(0, 0, 0, 1, 0, Double.POSITIVE_INFINITY, 0, 0, 0);
    public static final StreamCodec<FriendlyByteBuf, FreeFlightMotion> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, FreeFlightMotion::horizontal,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::ascent,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::descent,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::sprint,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::maximum,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::ceiling,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::softLimit,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::forcedDescent,
            ByteBufCodecs.DOUBLE, FreeFlightMotion::idleDescent,
            FreeFlightMotion::new);

    public double horizontalLimit(boolean sprinting) {
        return Math.min(this.maximum, this.horizontal * (sprinting ? this.sprint : 1));
    }

    public double ascentLimit(double y) {
        double remaining = this.ceiling - y;
        double speed = this.softLimit > 0 ? this.ascent * Math.clamp(remaining / this.softLimit, 0.0, 1.0) : this.ascent;
        return Math.min(speed, Math.max(0, remaining));
    }

    public double minimumDescent(double y) {
        return y > this.ceiling + 0.02 ? Math.max(this.forcedDescent, Math.min(this.descent, (y - this.ceiling) * 0.1)) : this.forcedDescent;
    }

    public Vec3 constrain(Vec3 motion, double y, boolean sprinting, boolean idle) {
        double limit = this.horizontalLimit(sprinting);
        double length = motion.horizontalDistance();
        double scale = length > limit ? limit / length : 1;
        double down = Math.max(this.minimumDescent(y), idle ? this.idleDescent : 0);
        double vertical = Math.min(Math.clamp(motion.y, -this.descent, this.ascentLimit(y)), down > 0 ? -down : Double.POSITIVE_INFINITY);
        return new Vec3(motion.x * scale, vertical, motion.z * scale);
    }
}
