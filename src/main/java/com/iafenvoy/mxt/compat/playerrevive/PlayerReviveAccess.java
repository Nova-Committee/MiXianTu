package com.iafenvoy.mxt.compat.playerrevive;

import net.minecraft.server.level.ServerPlayer;
import team.creative.playerrevive.PlayerRevive;
import team.creative.playerrevive.server.PlayerReviveServer;

final class PlayerReviveAccess {
    private PlayerReviveAccess() {
    }

    static boolean isDowned(ServerPlayer player) {
        return PlayerReviveServer.isBleeding(player) && PlayerReviveServer.timeLeft(player) > 0;
    }

    static boolean mayHelp(ServerPlayer helper, ServerPlayer target) {
        return !PlayerRevive.CONFIG.revive.teammatesOnly
                || helper.getTeam() != null && helper.getTeam().isAlliedTo(target.getTeam());
    }

    static void revive(ServerPlayer player) {
        PlayerReviveServer.revive(player);
    }
}
