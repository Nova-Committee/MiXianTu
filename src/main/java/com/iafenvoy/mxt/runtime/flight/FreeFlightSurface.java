package com.iafenvoy.mxt.runtime.flight;

import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;

final class FreeFlightSurface {
    private int x = Integer.MIN_VALUE, z = Integer.MIN_VALUE;
    private double height;

    double sample(LivingEntity player) {
        if (!(player.level() instanceof ServerLevel level)) return Double.NaN;
        int nextX = player.getBlockX() & ~7;
        int nextZ = player.getBlockZ() & ~7;
        if (level.dimensionType().hasCeiling() || level.getChunkSource().getChunkNow(nextX >> 4, nextZ >> 4) == null)
            return Double.NaN;
        if (this.x != nextX || this.z != nextZ) {
            ServerChunkCache chunks = level.getChunkSource();
            int surface = chunks.getGenerator().getBaseHeight(nextX + 4, nextZ + 4, Heightmap.Types.WORLD_SURFACE_WG, level, chunks.randomState());
            this.height = surface > level.getMinY() ? surface : Double.NaN;
            this.x = nextX;
            this.z = nextZ;
        }
        return this.height;
    }
}
