package com.iafenvoy.mxt.compat.jade;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.saturn.data.resource.Resource;
import com.iafenvoy.saturn.data.resourcebar.ResourceBarContext.Layout;
import com.iafenvoy.saturn.registry.SaturnResourceKeys;
import com.iafenvoy.saturn.screen.resourcebar.ResourceBarOverlay;
import com.iafenvoy.saturn.screen.resourcebar.ResourceBarRenderState;
import com.iafenvoy.saturn.util.DefinitionText;
import com.iafenvoy.saturn.util.TooltipText;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.NonNull;
import snownee.jade.JadeClient;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.BoxStyle;
import snownee.jade.api.ui.JadeUI;
import snownee.jade.api.view.ProgressView;
import snownee.jade.impl.ui.BoxElementImpl;
import snownee.jade.overlay.OverlayRenderer;
import snownee.jade.overlay.WailaTickHandler;

import java.util.List;

public enum EntityResourceBarComponentProvider implements IEntityComponentProvider {
    INSTANCE;

    private static final Identifier ID = Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "entity_resource_bars");

    @Override
    public void appendTooltip(@NonNull ITooltip tooltip, EntityAccessor accessor, @NonNull IPluginConfig config) {
        if (!(accessor.getRawEntity() instanceof LivingEntity entity)) return;
        List<ResourceBarRenderState> targetBars = ResourceBarOverlay.row(entity, Layout.TARGET_OVERLAY);
        List<ResourceBarRenderState> bossBars = ResourceBarOverlay.row(entity, Layout.BOSS_OVERLAY);
        if (targetBars.isEmpty() && bossBars.isEmpty()) return;

        ITooltip rows = JadeUI.tooltip();
        Registry<Resource> resources = entity.registryAccess().lookupOrThrow(SaturnResourceKeys.RESOURCE);
        for (ResourceBarRenderState bar : targetBars) add(rows, bar, resources.get(bar.id()).isPresent());
        for (ResourceBarRenderState bar : bossBars) add(rows, bar, resources.get(bar.id()).isPresent());
        tooltip.add(JadeUI.box(rows, BoxStyle.transparent()).tag(ID).alignSelfStretch());
    }

    private static void add(ITooltip rows, ResourceBarRenderState bar, boolean registeredResource) {
        Component name = registeredResource ? DefinitionText.nameOrId(SaturnResourceKeys.RESOURCE, bar.id())
                : bar.name().orElseGet(() -> Component.literal(bar.id().toString()));
        // Jade tracks progress animations by element tag. Each resource and bar index needs its own tag.
        Identifier tag = ID.withSuffix("/" + bar.id().getNamespace() + "/" + bar.id().getPath() + "/" + bar.index());
        ProgressView progress = new ProgressView(ProgressView.Part.of((float) bar.percentage()), label(bar, name),
                JadeUI.progressStyle().canDecrease(true), BoxStyle.nestedBox());
        rows.add(JadeUI.progress(progress).tag(tag).alignSelfStretch());
    }

    private static Component label(ResourceBarRenderState bar, Component name) {
        String value = switch (bar.valueDisplay()) {
            case NONE -> "";
            case CURRENT -> TooltipText.number(bar.current());
            case CURRENT_AND_MAXIMUM -> TooltipText.number(bar.current()) + " / " + TooltipText.number(bar.maximum());
            case PERCENTAGE -> TooltipText.number(bar.percentage() * 100.0D) + "%";
        };
        return value.isEmpty() ? name : name.copy().append("  ").append(value);
    }

    public static boolean showingTargetBars() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || !(minecraft.crosshairPickEntity instanceof LivingEntity target)) return false;
        WailaTickHandler handler = JadeClient.tickHandler();
        BoxElementImpl box = handler.rootElement;
        return box != null && handler.state != null && handler.state.accessor() instanceof EntityAccessor entity
                && entity.getRawEntity() == target && !box.getTooltip().get(ID).isEmpty()
                && OverlayRenderer.shouldShow() && OverlayRenderer.shouldShowImmediately(box);
    }

    @Override
    public @NonNull Identifier getUid() {
        return ID;
    }
}
