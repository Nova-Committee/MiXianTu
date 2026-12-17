package com.iafenvoy.mxt.runtime.shield;

import com.iafenvoy.mxt.data.shield.EnergyShield;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiConsumer;

public final class ShieldBurst {
    private static final double RANGE = 32;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));

    private ShieldBurst() {
    }

    static boolean inRange(Vec3 eye, Vec3 center, double radius) {
        return Math.abs(eye.distanceTo(center) - radius) < RANGE;
    }

    public static void emit(Vec3 eye, Vec3 center, EnergyShield shield, BiConsumer<Vec3, Vec3> particle) {
        double radius = shield.radius();
        if (!inRange(eye, center, radius)) return;
        EnergyShield.Effects effects = shield.effects();
        double distance = eye.distanceTo(center);
        // Uniformly sample only the spherical cap within particle range, even on a 1024-block shield.
        boolean full = distance + radius <= RANGE;
        double span = full ? 2 : (RANGE * RANGE - (distance - radius) * (distance - radius)) / (2 * distance * radius);
        Vec3 axis = full ? new Vec3(0, 1, 0) : eye.subtract(center).normalize();
        Vec3 right = axis.cross(Math.abs(axis.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        Vec3 up = axis.cross(right);
        for (int i = 0; i < effects.count(); i++) {
            double height = 1 - span * (i + 0.5) / effects.count();
            double width = Math.sqrt(Math.max(0, 1 - height * height));
            double angle = i * GOLDEN_ANGLE;
            Vec3 normal = axis.scale(height).add(right.scale(width * Math.cos(angle))).add(up.scale(width * Math.sin(angle)));
            particle.accept(center.add(normal.scale(radius)), normal.scale(effects.speed()));
        }
    }
}
