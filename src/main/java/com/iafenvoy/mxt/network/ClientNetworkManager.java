package com.iafenvoy.mxt.network;

import com.iafenvoy.mxt.network.payload.*;
import com.iafenvoy.mxt.runtime.shield.ShieldPrediction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.MainThreadPayloadHandler;

@EventBusSubscriber(Dist.CLIENT)
public final class ClientNetworkManager {
    @SubscribeEvent
    public static void registerClintPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(ShieldBreakS2CPayload.TYPE, new MainThreadPayloadHandler<>(ShieldPrediction::shatter));
        event.register(ShieldAccessS2CPayload.TYPE, new MainThreadPayloadHandler<>(ShieldPrediction::receive));
        event.register(RiftSyncS2CPayload.TYPE, new MainThreadPayloadHandler<>(ClientNetworkHandler::onRiftSync));
        event.register(RiftEditorS2CPayload.TYPE, new MainThreadPayloadHandler<>(ClientNetworkHandler::onRiftEditor));
        event.register(ProfilerSnapshotS2CPayload.TYPE, new MainThreadPayloadHandler<>(ClientNetworkHandler::onProfilerSnapshot));
        event.register(FreeFlightS2CPayload.TYPE, new MainThreadPayloadHandler<>(ClientNetworkHandler::onFreeFlight));
        event.register(AuraStateS2CPayload.TYPE, new MainThreadPayloadHandler<>(ClientNetworkHandler::onAuraState));
        event.register(SpiritCraftingStateS2CPayload.TYPE, new MainThreadPayloadHandler<>(ClientNetworkHandler::onSpiritCraftingState));
        event.register(FormationStructureS2CPayload.TYPE, new MainThreadPayloadHandler<>(ClientNetworkHandler::onFormationStructure));
    }
}
