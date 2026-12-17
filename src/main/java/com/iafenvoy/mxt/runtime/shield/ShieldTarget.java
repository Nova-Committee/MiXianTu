package com.iafenvoy.mxt.runtime.shield;

import com.iafenvoy.mxt.attachment.ShieldAttachment.Field;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

// Never added to the world. Vanilla attacks need a living target for critical hits and enchantments.
final class ShieldTarget extends ArmorStand {
    private final Field field;
    private final Vec3 center;
    private final Vec3 point;
    private double received;

    ShieldTarget(ServerLevel level, Field field, Vec3 center, Vec3 point) {
        super(level, point.x, point.y, point.z);
        this.field = field;
        this.center = center;
        this.point = point;
        this.setBoundingBox(new AABB(point, point));
    }

    @Override
    public boolean ignoreExplosion(@NonNull Explosion explosion) {
        return false;
    }

    @Override
    public boolean skipAttackInteraction(@NonNull Entity source) {
        return false;
    }

    double received() {
        return this.received;
    }

    @Override
    public boolean hurtServer(@NonNull ServerLevel level, @NonNull DamageSource source, float damage) {
        if (!ShieldService.damage(level, this.field, this.center, this.point, damage)) return false;
        this.received += damage;
        return true;
    }
}
