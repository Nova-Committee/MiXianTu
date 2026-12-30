package com.iafenvoy.mxt.probe.cultivation;

import net.minecraft.world.entity.LivingEntity;
import com.iafenvoy.mxt.event.OfflineCultivationEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = "mxt_test")
final class OfflineProbeEvents {
    static final Map<UUID, LivingEntity> bodies = new HashMap<>();

    static UUID tracking;
    static int resumed;
    static UUID excluded;

    @SubscribeEvent
    public static void capture(OfflineCultivationEvent.Capture event) {
        if (event.cultivator.playerId().equals(excluded)) event.setCanceled(true);
        if (event.cultivator.player().isPresent() && event.cultivator.playerId().equals(tracking)) event.cultivator.state().putInt("mxt_test:retreat", 41);
    }

    @SubscribeEvent
    public static void restore(OfflineCultivationEvent.Restore event) {
        if (event.cultivator.player().isEmpty() && event.cultivator.playerId().equals(tracking)
                && !event.cultivator.entity().getUUID().equals(tracking) && event.cultivator.cultivation().cultivating())
            event.cultivator.state().putInt("mxt_test:retreat", event.cultivator.state().getIntOr("mxt_test:retreat", 0) + 1);
        bodies.put(event.cultivator.playerId(), event.cultivator.entity());
    }

    @SubscribeEvent
    public static void resume(OfflineCultivationEvent.Resume event) {
        if (event.cultivator.player().isPresent() && event.cultivator.playerId().equals(tracking)) resumed = event.cultivator.state().getIntOr("mxt_test:retreat", 0);
        bodies.remove(event.cultivator.playerId());
    }
}
