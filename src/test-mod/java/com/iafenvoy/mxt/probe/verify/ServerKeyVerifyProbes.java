package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.mxt.attachment.CultivationAttachment;
import com.iafenvoy.mxt.attachment.FlightAttachment;
import com.iafenvoy.mxt.registry.MxtServerKeys;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.saturn.data.ability.Ability;
import com.iafenvoy.saturn.network.payload.KeybindChangeC2SPayload;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.runtime.keybind.KeybindManager;
import com.iafenvoy.saturn.runtime.keybind.ServerKey;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.network.connection.ConnectionType;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.List;
import java.util.UUID;

public final class ServerKeyVerifyProbes {
    private ServerKeyVerifyProbes() {
    }

    public static List<Probe> probes() {
        return List.of(
                Probe.kitted("verify/server_keys/cultivation", ServerKeyVerifyProbes::cultivation),
                Probe.of("verify/server_keys/back_slot", ServerKeyVerifyProbes::backSlot),
                Probe.of("verify/server_keys/flight_descend", ServerKeyVerifyProbes::flightDescend));
    }

    private static void cultivation(ProbeContext context) {
        ServerPlayer player = context.player();
        CultivationAttachment cultivation = player.getData(MxtAttachments.CULTIVATION);
        player.setOnGround(true);
        dispatch(context, MxtServerKeys.CULTIVATE, false);
        context.check("key release leaves cultivation stopped", !cultivation.cultivating());
        dispatch(context, MxtServerKeys.CULTIVATE, true);
        context.check("first press starts cultivation", cultivation.cultivating());
        dispatch(context, MxtServerKeys.CULTIVATE, false);
        context.check("key release leaves cultivation running", cultivation.cultivating());
        dispatch(context, MxtServerKeys.CULTIVATE, true);
        context.check("second press stops cultivation", !cultivation.cultivating());
    }

    private static void backSlot(ProbeContext context) {
        ServerPlayer player = context.player();
        ICurioStacksHandler back = CuriosApi.getCuriosInventory(player)
                .flatMap(inventory -> inventory.getStacksHandler("back_weapon")).orElse(null);
        if (!context.check("player has a Curios back slot", back != null && back.getStacks().getSlots() > 0)) return;
        assert back != null;
        IDynamicStackHandler stacks = back.getStacks();
        player.getInventory().setSelectedItem(ItemStack.EMPTY);
        stacks.setStackInSlot(0, new ItemStack(Items.IRON_SWORD));

        dispatch(context, MxtServerKeys.SWAP_BACK, false);
        context.check("key release leaves the item in the back slot",
                player.getMainHandItem().isEmpty() && stacks.getStackInSlot(0).is(Items.IRON_SWORD));
        dispatch(context, MxtServerKeys.SWAP_BACK, true);
        context.check("press swaps the first back slot into the hand",
                player.getMainHandItem().is(Items.IRON_SWORD) && stacks.getStackInSlot(0).isEmpty());
    }

    private static void flightDescend(ProbeContext context) {
        ServerPlayer player = context.player();
        ServerPlayer other = context.joinBeside(player, 2.0D, 0.0D);
        Holder<Ability> control = context.require(SaturnResourceKeys.ABILITY, "sword_control");
        Holder<Ability> mount = context.require(SaturnResourceKeys.ABILITY, "azure_sword_mount");
        player.removeData(MxtAttachments.FLIGHT);
        dispatch(context, MxtServerKeys.FLIGHT_DESCEND, true);
        context.check("pressing before takeoff does not create flight state", player.getExistingData(MxtAttachments.FLIGHT).isEmpty());
        context.check("the held state is isolated to the sender", !MxtServerKeys.isFlightDescendDown(other));

        FlightAttachment flight = player.getData(MxtAttachments.FLIGHT);
        try {
            flight.start(control, mount, context.level().getGameTime(), 0.0D, false, 0.05F, UUID.randomUUID());
            context.check("takeoff reads the descent key held before boarding", MxtServerKeys.isFlightDescendDown(player));
            flight.stop();
            flight.start(control, mount, context.level().getGameTime(), 0.0D, false, 0.05F, UUID.randomUUID());
            context.check("boarding again while held needs no additional message", MxtServerKeys.isFlightDescendDown(player));
            dispatch(context, MxtServerKeys.FLIGHT_DESCEND, false);
            context.check("key release disables descent", !MxtServerKeys.isFlightDescendDown(player));
            dispatch(context, MxtServerKeys.FLIGHT_DESCEND, true);
            MxtServerKeys.onLogout(new PlayerLoggedOutEvent(player));
            context.check("logging out clears descent for the next login", !MxtServerKeys.isFlightDescendDown(player));
        } finally {
            flight.stop();
            MxtServerKeys.onLogout(new PlayerLoggedOutEvent(player));
        }
    }

    private static void dispatch(ProbeContext context, ServerKey key, boolean pressed) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), context.level().registryAccess(), ConnectionType.NEOFORGE);
        try {
            KeybindChangeC2SPayload sent = new KeybindChangeC2SPayload(key, pressed);
            KeybindChangeC2SPayload.STREAM_CODEC.encode(buffer, sent);
            buffer.markReaderIndex();
            context.expect("key packet retains its namespaced identifier", buffer.readUtf(), key.key().toString());
            context.expect("key packet retains the edge after the identifier", buffer.readBoolean(), pressed);
            buffer.resetReaderIndex();
            KeybindChangeC2SPayload received = KeybindChangeC2SPayload.STREAM_CODEC.decode(buffer);
            context.check("Saturn key packet preserves " + key.key() + " edge " + pressed, sent.equals(received) && !buffer.isReadable());
            KeybindManager.onReceiveKey(received.key(), context.player(), received.pressed());
        } finally {
            buffer.release();
        }
    }
}
