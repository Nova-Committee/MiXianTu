package com.iafenvoy.mxt.runtime.shield;

import com.iafenvoy.mxt.attachment.ShieldAttachment;
import com.iafenvoy.mxt.attachment.ShieldAttachment.Field;
import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.registry.MxtAttachments;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber
public final class ShieldExplosions {
    private ShieldExplosions() {
    }

    @SubscribeEvent
    public static void detonate(ExplosionEvent.Detonate event) {
        ServerExplosion blast = event.getExplosion();
        ServerLevel level = blast.level();
        ShieldAttachment data = level.getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null || data.fields().isEmpty()) return;
        Vec3 origin = blast.center();
        Entity source = blast.getIndirectSourceEntity();
        if (source == null) source = blast.getDirectSourceEntity();
        List<Wall> walls = new ArrayList<>();
        for (Field field : data.fields()) {
            if (field.expires() <= level.getGameTime()) continue;
            EnergyShield shield = field.shield().value();
            Vec3 center = field.origin();
            if (shield.follow()) {
                Player owner = level.getPlayerByUUID(field.owner());
                if (owner == null || !owner.isAlive()) continue;
                center = owner.getBoundingBox().getCenter();
            }
            double radius = shield.radius();
            double distance = origin.distanceTo(center);
            if (Math.abs(distance - radius) > blast.radius() * 2) continue;
            boolean outside = distance >= radius;
            if (Math.abs(distance - radius) < 1.0E-6 && source != null)
                outside = source.getBoundingBox().getCenter().distanceTo(center) >= radius;
            boolean entry = outside && !ShieldService.allows(level, field, source, shield.entry());
            boolean exit = !ShieldService.allows(level, field, source, shield.exit());
            if (entry || exit) walls.add(new Wall(field, center, radius, outside, entry, exit));
        }
        if (walls.isEmpty()) return;
        // Filter against the intact surfaces before vanilla applies damage, including the breaking blast.
        for (Wall wall : walls) {
            event.getAffectedEntities().removeIf(e -> wall.blocks(origin, e.getBoundingBox().getCenter()));
            event.getAffectedBlocks().removeIf(p -> wall.blocks(origin, Vec3.atCenterOf(p)));
        }
        for (Wall wall : walls) {
            Vec3 point = wall.impact(origin);
            if (origin.distanceTo(point) > blast.radius() * 2) continue;
            if (walls.stream().anyMatch(other -> other != wall && other.blocks(origin, point))) continue;
            ShieldTarget target = new ShieldTarget(level, wall.field(), wall.center(), point);
            if (ServerExplosion.getSeenPercent(origin, target) > 0) event.getAffectedEntities().add(target);
        }
    }

    private record Wall(Field field, Vec3 center, double radius, boolean outside, boolean entry, boolean exit) {
        Vec3 impact(Vec3 origin) {
            Vec3 axis = origin.subtract(this.center);
            if (axis.lengthSqr() < 1.0E-12) axis = new Vec3(0, 1, 0);
            return this.center.add(axis.normalize().scale(this.outside && !this.entry ? -this.radius : this.radius));
        }

        boolean blocks(Vec3 origin, Vec3 end) {
            double r2 = this.radius * this.radius;
            boolean endInside = this.center.distanceToSqr(end) < r2;
            if (!this.outside) return !endInside && this.exit;
            if (endInside) return this.entry;
            Vec3 ray = end.subtract(origin);
            if (ray.lengthSqr() < 1.0E-12) return false;
            double t = Math.clamp(this.center.subtract(origin).dot(ray) / ray.lengthSqr(), 0, 1);
            return this.center.distanceToSqr(origin.add(ray.scale(t))) < r2 - 1.0E-8;
        }
    }
}
