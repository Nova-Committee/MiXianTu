package com.iafenvoy.mxt.registry;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.network.MxtServerKeys;
import com.iafenvoy.mxt.screen.information.InformationPanelScreen;
import com.iafenvoy.saturn.runtime.keybind.KeyMappingHolder;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.InputConstants.Type;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent.Post;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

@EventBusSubscriber(Dist.CLIENT)
public final class MxtKeyMappings {
    private static final Category CATEGORY = new Category(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "general"));

    public static final KeyMappingHolder SWAP_BACK = new KeyMappingHolder("key.mxt.swap_back", Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY).withServerKey(MxtServerKeys.SWAP_BACK);
    public static final KeyMappingHolder CULTIVATE = new KeyMappingHolder("key.mxt.cultivate", Type.KEYSYM, InputConstants.KEY_C, CATEGORY).withServerKey(MxtServerKeys.CULTIVATE);
    public static final KeyMappingHolder INFORMATION_PANEL = new KeyMappingHolder("key.mxt.information_panel", Type.KEYSYM, InputConstants.KEY_Z, CATEGORY);
    // Descending cannot be vanilla's sneak: sneaking is how a rider gets off a mount, so the flight has its own key.
    public static final KeyMappingHolder FLIGHT_DESCEND = new KeyMappingHolder("key.mxt.flight_descend", Type.KEYSYM, InputConstants.KEY_X, CATEGORY).withServerKey(MxtServerKeys.FLIGHT_DESCEND);

    private static boolean informationPanelDown;

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
    }

    @SubscribeEvent
    public static void tick(Post event) {
        tickInformationPanel();

    }

    // The panel's key is its own close key: with nothing open it opens the panel, over the panel it takes it back
    // down. Polled from the device like the wheel's keys - a press made while a screen is up never reaches the
    // mapping, and the release a screen change re-presses would read as a fresh press.
    private static void tickInformationPanel() {
        boolean down = INFORMATION_PANEL.isPhysicallyDown();
        if (down == informationPanelDown) return;
        informationPanelDown = down;
        if (!down) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) minecraft.setScreen(new InformationPanelScreen());
        else if (minecraft.screen instanceof InformationPanelScreen) minecraft.setScreen(null);
    }
}
