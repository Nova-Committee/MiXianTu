package com.iafenvoy.mxt.network;

import com.iafenvoy.mxt.network.payload.ChequeActionC2SPayload;
import com.iafenvoy.mxt.network.payload.PlayerTradeActionC2SPayload;
import com.iafenvoy.mxt.network.payload.ProfilerSubscriptionC2SPayload;
import com.iafenvoy.mxt.network.payload.StationTradeC2SPayload;
import com.iafenvoy.mxt.runtime.economy.PlayerTradeService;
import com.iafenvoy.mxt.screen.menu.ChequeTableMenu;
import com.iafenvoy.mxt.screen.menu.StationMenu;
import com.iafenvoy.mxt.util.ProfilerSubscriptions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class ServerNetworkHandler {
    static void onProfilerSubscription(ProfilerSubscriptionC2SPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player)
            ProfilerSubscriptions.update(player, payload.token(), payload.open());
    }

    static void onChequeAction(ChequeActionC2SPayload payload, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !(player.containerMenu instanceof ChequeTableMenu menu) || menu.containerId != payload.containerId())
            return;
        if (payload.checkIn()) menu.checkIn(player);
        else menu.checkOut(player);
    }

    static void onStationTrade(StationTradeC2SPayload payload, IPayloadContext context) {
        Player player = context.player();
        if (player.containerMenu instanceof StationMenu menu && menu.isCustomer())
            menu.trade(player, payload.revision());
    }

    static void onPlayerTradeAction(PlayerTradeActionC2SPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player)
            PlayerTradeService.handleAction(player, payload.action(), payload.revision());
    }
}
