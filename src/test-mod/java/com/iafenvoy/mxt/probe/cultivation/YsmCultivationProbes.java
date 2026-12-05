package com.iafenvoy.mxt.probe.cultivation;

import com.iafenvoy.mxt.compat.ysm.YsmCultivationPlayback;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class YsmCultivationProbes {
    private YsmCultivationProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("cultivation/ysm_pose", YsmCultivationProbes::fallback));
    }

    private static void fallback(ProbeContext context) {
        YsmCultivationPlayback playback = new YsmCultivationPlayback();
        ServerPlayer player = context.player();
        context.check("idle does not require a YSM actor", !playback.update(player, false));
        context.check("a player without a YSM model uses PAL", !playback.update(player, true));
        context.check("repeated cultivation ticks keep the PAL fallback", !playback.update(player, true));
        context.check("exit releases a player without a YSM model", !playback.update(player, false));
    }
}
