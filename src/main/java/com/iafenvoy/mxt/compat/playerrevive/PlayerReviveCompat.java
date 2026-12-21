package com.iafenvoy.mxt.compat.playerrevive;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;

public final class PlayerReviveCompat {
    private PlayerReviveCompat() {
    }

    public static boolean isDowned(Entity entity) {
        return entity instanceof ServerPlayer player && player.isAlive()
                && ModList.get().isLoaded("playerrevive") && PlayerReviveAccess.isDowned(player);
    }

    public static void revive(Entity entity) {
        if (entity instanceof ServerPlayer player && isDowned(player)) PlayerReviveAccess.revive(player);
    }
}
