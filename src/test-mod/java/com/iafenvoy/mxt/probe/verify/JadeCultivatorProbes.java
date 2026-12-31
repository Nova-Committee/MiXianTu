package com.iafenvoy.mxt.probe.verify;

import com.iafenvoy.mxt.compat.jade.CultivatorComponentProvider;
import com.iafenvoy.mxt.compat.jade.CultivatorDataProvider;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.iafenvoy.mxt.registry.MxtResourceKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.pig.Pig;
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
    private JadeCultivatorProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("verify/jade/cultivator_info", JadeCultivatorProbes::tooltip));
    }

    private static void tooltip(ProbeContext context) {
        ServerLevel level = context.level();
        Pig npc = new Pig(EntityType.PIG, level);
        EntityAccessor accessor = new EntityAccessorImpl.Builder().level(level).player(context.player())
                .entity(npc).hit(new EntityHitResult(npc)).build();
        CompoundTag empty = new CompoundTag();
        CultivatorDataProvider.INSTANCE.appendServerData(empty, accessor);
        leg(context, "unbound cultivator without a realm sends no info", empty.isEmpty());
        npc.getData(MxtAttachments.CULTIVATION).setRealmStage(context.require(MxtResourceKeys.REALM_STAGE, "foundation"));
        CompoundTag after = new CompoundTag();
        CultivatorDataProvider.INSTANCE.appendServerData(after, accessor);

        Minecraft minecraft = Minecraft.getInstance();
        Future<Boolean> rowsMatch = minecraft.submit(() -> {
            if (minecraft.level == null || minecraft.player == null) return false;
            Pig clientNpc = new Pig(EntityType.PIG, minecraft.level);
            List<String> expected = List.of(
                    row("info.mxt.realm", Component.translatable("mxt.realm_stage.mxt_test.foundation")));
            return rows(minecraft, clientNpc, empty).isEmpty()
                    && rows(minecraft, clientNpc, after).equals(expected);
        });
        context.after(20, () -> {
            if (rowsMatch.state() == Future.State.FAILED) context.note(rowsMatch.exceptionNow().toString());
            leg(context, "tooltip lists the realm from a mob cultivation attachment",
                    rowsMatch.state() == Future.State.SUCCESS && rowsMatch.resultNow());
            npc.discard();
            context.done();
        });
    }

    private static List<String> rows(Minecraft minecraft, Pig npc, CompoundTag data) {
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
