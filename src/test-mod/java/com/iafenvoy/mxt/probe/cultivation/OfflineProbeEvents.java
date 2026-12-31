package com.iafenvoy.mxt.probe.cultivation;

import com.iafenvoy.mxt.event.CultivationAdvanceEvent;
import com.iafenvoy.mxt.event.OfflineCultivationEvent;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = "mxt_test")
final class OfflineProbeEvents {
    static final Map<UUID, LivingEntity> bodies = new HashMap<>();

    static UUID paused;
    static UUID blocked;
    static OfflineCultivationEvent.BeforeResume held;

    @SubscribeEvent
    public static void pause(OfflineCultivationEvent.BeforeTick event) {
        if (event.cultivator.playerId().equals(paused)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void block(OfflineCultivationEvent.BeforeResume event) {
        if (!event.cultivator.playerId().equals(blocked)) return;
        held = event;
        event.setCanceled(true);
    }

    static UUID tracking;
    static int resumed;
    static UUID excluded;
    static UUID decision;
    static long decisionTick;

    @SubscribeEvent
    public static void decision(CultivationAdvanceEvent event) {
        if (event.getCultivator().playerId().equals(decision) && event.getLogicalTick() == decisionTick) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void capture(OfflineCultivationEvent.Capture event) {
        if (event.cultivator.playerId().equals(excluded)) event.setCanceled(true);
        if (event.cultivator.player().isPresent() && event.cultivator.playerId().equals(tracking))
            event.cultivator.state().putInt("mxt_test:retreat", 41);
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
        if (event.cultivator.player().isPresent() && event.cultivator.playerId().equals(tracking))
            resumed = event.cultivator.state().getIntOr("mxt_test:retreat", 0);
        bodies.remove(event.cultivator.playerId());
    }
}
