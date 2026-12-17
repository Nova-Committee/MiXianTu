package com.iafenvoy.mxt.compat.npco;

import com.iafenvoy.mxt.data.npc.NpcProfile;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.neoforged.fml.ModList;

public final class NpcoIntegration {
    private static final String MOD_ID = "npco";

    private NpcoIntegration() {
    }

    public static void register() {
        if (ModList.get().isLoaded(MOD_ID)) NpcoCultivators.register();
    }

    public static boolean matches(Entity entity) {
        return ModList.get().isLoaded(MOD_ID) && NpcoCultivators.matches(entity);
    }

    public static void initialize(Entity entity, Holder<NpcProfile> profile) {
        if (entity.level() instanceof ServerLevel level && ModList.get().isLoaded(MOD_ID))
            NpcoCultivators.initialize(level, entity, profile);
    }
}
