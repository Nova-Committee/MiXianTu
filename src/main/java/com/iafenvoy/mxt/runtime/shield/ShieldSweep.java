package com.iafenvoy.mxt.runtime.shield;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ShieldSweep {
    private ShieldSweep() {
    }

    public static double blockedTime(AABB box, Vec3 center, Vec3 motion, double radius, boolean enter, boolean exit) {
        boolean outside = box.getCenter().distanceToSqr(center) >= radius * radius;
        if (!(outside ? enter : exit)) return hit(box, center, motion, radius, outside);
        if (!outside || exit || !Double.isFinite(hit(box, center, motion, radius, true)))
            return Double.POSITIVE_INFINITY;
        double reverse = hit(box.move(motion), center, motion.scale(-1), radius, true);
        return Double.isFinite(reverse) ? 1 - reverse : Double.POSITIVE_INFINITY;
    }

    // In box space the sphere centre moves by -delta. Both squared distance functions are convex.
    public static double hit(AABB box, Vec3 center, Vec3 delta, double radius, boolean entry) {
        double r2 = radius * radius;
        AABB path = box.expandTowards(delta);
        if (path.distanceToSqr(center) >= r2 || distance(path, center, true) <= r2) return Double.POSITIVE_INFINITY;
        Vec3 relative = box.getCenter().subtract(center);
        double start = distance(box, center, !entry);
        boolean partial = entry ? start < r2 : start > r2;
        if (partial) {
            // A field can open across an entity. Allow retreat to the original side.
            if ((relative.lengthSqr() >= r2) != entry) return Double.POSITIVE_INFINITY;
            if (entry ? relative.dot(delta) < 0 : relative.add(delta).lengthSqr() > relative.lengthSqr()) return 0;
            return Double.POSITIVE_INFINITY;
        }
        double low = 0, high = 1;
        if (entry && distance(box, center.subtract(delta), false) >= r2) {
            // The endpoints can both miss. Locate the minimum by the sign of the distance derivative.
            for (int i = 0; i < 48; i++) {
                double t = (low + high) * 0.5;
                Vec3 p = center.subtract(delta.scale(t));
                if (closest(box, p).subtract(p).dot(delta) < 0) low = t;
                else high = t;
            }
            if (distance(box, center.subtract(delta.scale(high)), false) >= r2) return Double.POSITIVE_INFINITY;
            low = 0;
        } else if (!entry && distance(box, center.subtract(delta), true) <= r2) return Double.POSITIVE_INFINITY;
        for (int i = 0; i < 40; i++) {
            double t = (low + high) * 0.5;
            double d = distance(box, center.subtract(delta.scale(t)), !entry);
            if (entry ? d < r2 : d > r2) high = t;
            else low = t;
        }
        return high;
    }

    private static Vec3 closest(AABB box, Vec3 p) {
        return new Vec3(Math.clamp(p.x, box.minX, box.maxX), Math.clamp(p.y, box.minY, box.maxY),
                Math.clamp(p.z, box.minZ, box.maxZ));
    }

    private static double distance(AABB box, Vec3 p, boolean far) {
        if (!far) return box.distanceToSqr(p);
        double x = Math.max(Math.abs(box.minX - p.x), Math.abs(box.maxX - p.x));
        double y = Math.max(Math.abs(box.minY - p.y), Math.abs(box.maxY - p.y));
        double z = Math.max(Math.abs(box.minZ - p.z), Math.abs(box.maxZ - p.z));
        return x * x + y * y + z * z;
    }
}
