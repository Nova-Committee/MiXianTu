package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.jupiter.config.entry.BooleanEntry;
import com.iafenvoy.mxt.compat.ysm.YsmCompatibilityNotice;
import com.iafenvoy.mxt.config.MxtClientConfig;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class YsmNoticeProbes {
    private YsmNoticeProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("verify/ysm_join_notice", YsmNoticeProbes::onJoin));
    }

    private static void onJoin(ProbeContext context) {
        BooleanEntry setting = MxtClientConfig.INSTANCE.compat.showYsmNotice;
        boolean previous = setting.getValue();
        try {
            context.expect("notice defaults on", setting.getDefaultValue(), true);
            setting.setValue(true);
            context.expect("without YSM", YsmCompatibilityNotice.joinMessage(false), null);
            Component notice = Component.translatable("message.mxt.compat.ysm");
            context.expect("first join with YSM", YsmCompatibilityNotice.joinMessage(true), notice);
            context.expect("next join with YSM", YsmCompatibilityNotice.joinMessage(true), notice);
            setting.setValue(false);
            context.expect("disabled in client settings", YsmCompatibilityNotice.joinMessage(true), null);
        } finally {
            setting.setValue(previous);
        }
    }
}
