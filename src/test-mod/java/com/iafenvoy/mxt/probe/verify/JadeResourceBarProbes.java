package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.mxt.compat.jade.EntityResourceBarComponentProvider;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtEntityTypes;
import com.iafenvoy.saturn.attachment.ResourceHolderAttachment;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.registry.SaturnAttachments;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.screen.resourcebar.ResourceBarFixedEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import snownee.jade.JadeClient;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IWailaConfig;
import snownee.jade.api.ui.BoxElement;
import snownee.jade.api.ui.BoxStyle;
import snownee.jade.api.ui.JadeUI;
import snownee.jade.impl.WailaClientRegistration;
import snownee.jade.impl.ui.BoxElementImpl;
import snownee.jade.overlay.WailaTickHandler;

import java.util.List;
import java.util.concurrent.Future;

public final class JadeResourceBarProbes {
    private JadeResourceBarProbes() {}

    public static List<Probe> probes() {
        return List.of(Probe.of("verify/jade/entity_resource_bars", JadeResourceBarProbes::tooltip));
    }

    private static void tooltip(ProbeContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        Future<Checks> result = minecraft.submit(() -> sample(minecraft));
        context.after(20, () -> {
            Checks checks = result.state() == Future.State.SUCCESS ? result.resultNow() : null;
            if (result.state() == Future.State.FAILED) context.note(result.exceptionNow().toString());
            check(context, "an entity without values adds no rows", checks != null && checks.empty);
            check(context, "both resource bars appear in the same Jade section", checks != null && checks.grouped);
            check(context, "an active Jade section suppresses both fixed rows", checks != null && checks.suppressed);
            check(context, "hiding Jade restores both fixed rows", checks != null && checks.fallback);
            context.done();
        });
    }

    private static Checks sample(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null) return new Checks(false, false, false, false);
        CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
        EntityAccessor accessor = WailaClientRegistration.instance().entityAccessor().level(level).player(player)
                .entity(npc).hit(new EntityHitResult(npc)).build();
        EntityResourceBarComponentProvider provider = EntityResourceBarComponentProvider.INSTANCE;
        IWailaConfig config = IWailaConfig.get();
        ITooltip tooltip = JadeUI.tooltip();
        provider.appendTooltip(tooltip, accessor, config.plugin());
        boolean empty = tooltip.isEmpty();

        ResourceHolderAttachment resources = npc.getData(SaturnAttachments.RESOURCE_HOLDER);
        Registry<Resource> registry = level.registryAccess().lookupOrThrow(SaturnResourceKeys.RESOURCE);
        resources.set(registry.get(Identifier.parse("mxt_test:qi")).orElseThrow(), 25.0D, 0.0D, 100.0D, 0L, "probe");
        resources.set(registry.get(Identifier.parse("mxt_test:spirit_power")).orElseThrow(), 75.0D, 0.0D, 100.0D, 0L, "probe");
        tooltip.add(Component.literal("Cultivator"));
        provider.appendTooltip(tooltip, accessor, config.plugin());
        List<LayoutElement> section = tooltip.get(provider.getUid());
        boolean grouped = section.size() == 1 && section.getFirst() instanceof BoxElement box
                && box.getTooltip().size() == 2;

        WailaTickHandler handler = JadeClient.tickHandler();
        BoxElementImpl previousElement = handler.rootElement;
        WailaTickHandler.State previousState = handler.state;
        Entity previousTarget = minecraft.crosshairPickEntity;
        boolean previousVisibility = config.general().shouldDisplayTooltip();
        IWailaConfig.DisplayMode previousMode = config.general().getDisplayMode();
        try {
            handler.rootElement = (BoxElementImpl) JadeUI.box(tooltip, BoxStyle.nestedBox());
            handler.state = new WailaTickHandler.State(accessor, null, accessor.getServerData());
            minecraft.crosshairPickEntity = npc;
            config.general().setDisplayMode(IWailaConfig.DisplayMode.TOGGLE);
            config.general().setDisplayTooltip(true);
            ResourceBarFixedEntry target = ResourceBarFixedEntry.target();
            ResourceBarFixedEntry boss = ResourceBarFixedEntry.boss();
            boolean suppressed = !target.visible() && !boss.visible();
            config.general().setDisplayTooltip(false);
            return new Checks(empty, grouped, suppressed, target.visible() && boss.visible());
        } finally {
            handler.rootElement = previousElement;
            handler.state = previousState;
            minecraft.crosshairPickEntity = previousTarget;
            config.general().setDisplayMode(previousMode);
            config.general().setDisplayTooltip(previousVisibility);
        }
    }

    private static void check(ProbeContext context, String name, boolean successful) {
        context.check(name, successful);
        context.note(name + ": " + (successful ? "OK" : "MISMATCH"));
    }

    private record Checks(boolean empty, boolean grouped, boolean suppressed, boolean fallback) {}
}
