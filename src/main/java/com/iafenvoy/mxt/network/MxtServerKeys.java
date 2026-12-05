package com.iafenvoy.mxt.network;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.runtime.cultivation.CultivationMethodService.CultivationStep;
import com.iafenvoy.mxt.runtime.cultivation.CultivationModeService;
import com.iafenvoy.saturn.runtime.keybind.KeybindManager;
import com.iafenvoy.saturn.runtime.keybind.ServerKey;
import com.iafenvoy.saturn.runtime.resulting.Result;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber
public final class MxtServerKeys {
    public static final ServerKey SWAP_BACK = new ServerKey(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "swap_back"));
    public static final ServerKey CULTIVATE = new ServerKey(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "cultivate"));
    public static final ServerKey FLIGHT_DESCEND = new ServerKey(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "flight_descend"));

    // Session input is received before boarding and remains held across vehicle changes.
    private static final Set<UUID> FLIGHT_DESCEND_HELD = new HashSet<>();

    private MxtServerKeys() {
    }

    public static void register() {
        KeybindManager.register(SWAP_BACK, MxtServerKeys::swapBack);
        KeybindManager.register(CULTIVATE, MxtServerKeys::cultivate);
        KeybindManager.register(FLIGHT_DESCEND, MxtServerKeys::descend);
    }

    private static void swapBack(Player sender, boolean pressed) {
        if (!pressed || !(sender instanceof ServerPlayer player)) return;
        ItemStack hand = player.getMainHandItem();
        CuriosApi.getCuriosInventory(player).flatMap(handler -> handler.getStacksHandler("back_weapon")).ifPresent(back -> {
            IDynamicStackHandler stacks = back.getStacks();
            if (stacks.getSlots() <= 0) return;
            ItemStack target = stacks.getStackInSlot(0);
            SlotContext slot = new SlotContext("back_weapon", player, 0, false, back.getRenders().getFirst());
            if (!hand.isEmpty() && !CuriosApi.isStackValid(slot, hand)) return;
            stacks.setStackInSlot(0, hand.copy());
            player.getInventory().setSelectedItem(target);
        });
    }

    private static void cultivate(Player sender, boolean pressed) {
        if (!pressed || !(sender instanceof ServerPlayer player)) return;
        Result<CultivationStep> result = CultivationModeService.toggle(player);
        boolean stepped = result instanceof Result.SuccessResult<CultivationStep> ok && (ok.data().started() || ok.data().stopped());
        if (!stepped) CultivationModeService.notifyFailure(player, result);
    }

    private static void descend(Player sender, boolean pressed) {
        if (!(sender instanceof ServerPlayer player)) return;
        if (pressed) FLIGHT_DESCEND_HELD.add(player.getUUID());
        else FLIGHT_DESCEND_HELD.remove(player.getUUID());
    }

    public static boolean isFlightDescendDown(ServerPlayer player) {
        return FLIGHT_DESCEND_HELD.contains(player.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerLoggedOutEvent event) {
        FLIGHT_DESCEND_HELD.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FLIGHT_DESCEND_HELD.clear();
    }
}
