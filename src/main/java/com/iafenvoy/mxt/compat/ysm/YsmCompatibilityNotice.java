package com.iafenvoy.mxt.compat.ysm;

import com.iafenvoy.mxt.config.MxtClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(Dist.CLIENT)
public final class YsmCompatibilityNotice {
    private YsmCompatibilityNotice() {
    }

    @SubscribeEvent
    public static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        Component notice = joinMessage(ModList.get().isLoaded("yes_steve_model"));
        if (notice != null) Minecraft.getInstance().gui.getChat().addClientSystemMessage(notice);
    }

    public static @Nullable Component joinMessage(boolean ysmLoaded) {
        if (!ysmLoaded || !MxtClientConfig.INSTANCE.compat.showYsmNotice.getValue()) return null;
        return Component.translatable("message.mxt.compat.ysm");
    }
}
