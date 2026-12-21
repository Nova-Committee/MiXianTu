package com.iafenvoy.mxt.api;

import com.iafenvoy.mxt.runtime.shield.ShieldService;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Implement on a moving entity that should resolve a blocked shield crossing as a projectile impact.
 * Vanilla projectiles already participate through their normal impact event and hit logic.
 * Ordinary entities without this contract retain movement collision and contact actions only.
 */
public interface ShieldProjectile {
    /**
     * Resolves a possible shield hit before a projectile applies a custom effect ahead of its movement.
     * Regular movement and vanilla impact events already perform this check.
     *
     * @param projectile  the live projectile at the beginning of its path
     * @param destination the proposed impact point, not the end of the remaining flight
     * @return true if the shield intercepted the shot and the caller must skip its pending effect
     */
    static boolean intercept(Entity projectile, Vec3 destination) {
        return projectile instanceof ShieldProjectile && ShieldService.blocked(projectile, destination.x, destination.y, destination.z);
    }

    /**
     * Returns the shooter used for entry and exit checks, or null if unknown.
     * An unknown shooter cannot pass through a shield.
     */
    @Nullable Entity mxt$shieldOwner();

    /**
     * Runs on the server once the shield has intercepted this projectile, after its projectile action.
     * Forward the hit to the projectile's usual collision handler. The hit location is on the sphere;
     * the temporary entity accepts damage for the shield and must not be retained or added to the level.
     * The framework discards the projectile after the callback if it is still present.
     *
     * @param hit the shield contact, with a damage target valid only during this call
     */
    void mxt$onShieldImpact(EntityHitResult hit);
}
