package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.mxt.compat.jade.CultivatorComponentProvider;
import com.iafenvoy.mxt.compat.jade.CultivatorDataProvider;
import com.iafenvoy.mxt.data.npc.NpcProfile;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtEntityTypes;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import com.iafenvoy.mxt.runtime.npc.NpcService;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.EntityHitResult;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IWailaConfig;
import snownee.jade.api.ui.JadeUI;
import snownee.jade.api.ui.TextElement;
import snownee.jade.impl.EntityAccessorImpl;
import snownee.jade.impl.WailaClientRegistration;

import java.util.List;
import java.util.concurrent.Future;

public final class JadeCultivatorProbes {
    private JadeCultivatorProbes() {}

    public static List<Probe> probes() {
        return List.of(Probe.of("verify/jade/cultivator_info", JadeCultivatorProbes::tooltip));
    }

    private static void tooltip(ProbeContext context) {
        ServerLevel level = context.level();
        CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
        EntityAccessor accessor = new EntityAccessorImpl.Builder().level(level).player(context.player())
                .entity(npc).hit(new EntityHitResult(npc)).build();
        CompoundTag empty = new CompoundTag();
        CultivatorDataProvider.INSTANCE.appendServerData(empty, accessor);
        leg(context, "unbound cultivator without a realm sends no info", empty.isEmpty());
        Holder<NpcProfile> profile = context.require(MxtResourceKeys.NPC_PROFILE, "wanderer");
        leg(context, "cultivator profile binds", NpcService.bind(level, npc, profile, 5L));
        CompoundTag before = new CompoundTag();
        CultivatorDataProvider.INSTANCE.appendServerData(before, accessor);
        npc.getData(MxtAttachments.CULTIVATION).setRealmStage(context.require(MxtResourceKeys.REALM_STAGE, "foundation"));
        CompoundTag after = new CompoundTag();
        CultivatorDataProvider.INSTANCE.appendServerData(after, accessor);

        Minecraft minecraft = Minecraft.getInstance();
        Future<Boolean> rowsMatch = minecraft.submit(() -> {
            if (minecraft.level == null || minecraft.player == null) return false;
            CultivatorEntity clientNpc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), minecraft.level);
            Component paths = ComponentUtils.formatList(List.of(Component.translatable("mxt.cultivation_path.mxt_test.sword_cultivation"),
                    Component.translatable("mxt.cultivation_path.mxt_test.talisman_cultivation"),
                    Component.translatable("mxt.profession.mxt_test.alchemist")), component -> component);
            List<String> expected = List.of(
                    row("jade.mxt.cultivator_info.profile", Component.translatable("mxt.npc_profile.mxt_test.wanderer")),
                    row("mxt.npc_role_group.mxt.identity", Component.translatable("mxt.identity.mxt_test.wanderer")),
                    row("mxt.npc_role_group.mxt.cultivation_path", paths),
                    row("info.mxt.realm", Component.translatable("mxt.realm_stage.mxt_test.foundation")));
            return rows(minecraft, clientNpc, empty).isEmpty()
                    && rows(minecraft, clientNpc, before).equals(expected.subList(0, 3))
                    && rows(minecraft, clientNpc, after).equals(expected);
        });
        context.after(20, () -> {
            if (rowsMatch.state() == Future.State.FAILED) context.note(rowsMatch.exceptionNow().toString());
            leg(context, "tooltip lists one translated cultivation path row, including legacy translations",
                    rowsMatch.state() == Future.State.SUCCESS && rowsMatch.resultNow());
            npc.discard();
            context.done();
        });
    }

    private static List<String> rows(Minecraft minecraft, CultivatorEntity npc, CompoundTag data) {
        EntityAccessor accessor = WailaClientRegistration.instance().entityAccessor().level(minecraft.level).player(minecraft.player)
                .entity(npc).hit(new EntityHitResult(npc)).serverData(data).build();
        CultivatorComponentProvider provider = CultivatorComponentProvider.INSTANCE;
        ITooltip tooltip = JadeUI.tooltip();
        provider.appendTooltip(tooltip, accessor, IWailaConfig.get().plugin());
        return tooltip.get(provider.getUid()).stream().map(TextElement.class::cast).map(TextElement::getString).toList();
    }

    private static String row(String label, Component value) {
        return Component.translatable("jade.mxt.cultivator_info.entry", Component.translatable(label), value).getString();
    }

    private static void leg(ProbeContext context, String message, boolean matches) {
        context.check(message, matches);
        context.note(message + ": " + (matches ? "OK" : "MISMATCH"));
    }
}
