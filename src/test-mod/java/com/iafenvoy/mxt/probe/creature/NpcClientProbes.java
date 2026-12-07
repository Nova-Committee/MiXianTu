package com.iafenvoy.mxt.probe.creature;

import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.iafenvoy.mxt.registry.MxtEntityTypes;
import com.iafenvoy.mxt.render.animation.NpcCultivationPose;
import com.iafenvoy.mxt.render.entity.CultivatorRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;

import java.util.List;
import java.util.concurrent.Future;

public final class NpcClientProbes {
    private NpcClientProbes() {}

    public static List<Probe> probes() {
        return List.of(Probe.of("creature/npc_render_dispatch", NpcClientProbes::dispatch),
                Probe.of("creature/npc_cultivation_pose", NpcClientProbes::cultivationPose));
    }

    private static void dispatch(ProbeContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        Future<Boolean> dispatched = minecraft.submit(() -> {
            ClientLevel level = minecraft.level;
            if (level == null) return false;
            CultivatorEntity npc = new CultivatorEntity(MxtEntityTypes.CULTIVATOR.get(), level);
            EntityRenderDispatcher dispatcher = minecraft.getEntityRenderDispatcher();
            EntityRenderer<? super CultivatorEntity, ?> renderer = dispatcher.getRenderer(npc);
            return renderer instanceof CultivatorRenderer
                    && dispatcher.getRenderer(dispatcher.extractEntity(npc, 0.0F)) == renderer;
        });
        context.after(20, () -> {
            boolean matches = dispatched.state() == Future.State.SUCCESS && dispatched.resultNow();
            context.check("the extracted NPC state selects the same cultivator renderer", matches);
            context.note("NPC renderer dispatch: " + (matches ? "OK" : "MISMATCH"));
            context.done();
        });
    }

    private static void cultivationPose(ProbeContext context) {
        Future<Float> offset = Minecraft.getInstance().submit(() -> {
            NpcCultivationPose cultivation = NpcCultivationPose.current();
            if (cultivation == null) return Float.NaN;
            PoseStack poses = new PoseStack();
            poses.scale(-1.0F, -1.0F, 1.0F);
            cultivation.applyRoot(poses);
            return poses.last().pose().m31();
        });
        context.after(20, () -> {
            boolean grounded = offset.state() == Future.State.SUCCESS && offset.resultNow() == -10.0F / 16.0F;
            context.check("the real cultivation clip lowers the model by ten pixels after the living renderer's flip", grounded);
            context.note("NPC cultivation pose: " + (grounded ? "OK" : "MISMATCH"));
            context.done();
        });
    }
}
