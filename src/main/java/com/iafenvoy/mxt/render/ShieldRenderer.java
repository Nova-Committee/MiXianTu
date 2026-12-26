package com.iafenvoy.mxt.render;

import com.iafenvoy.mxt.MiXianTu;
import com.iafenvoy.mxt.attachment.ShieldAttachment;
import com.iafenvoy.mxt.data.shield.EnergyShield;
import com.iafenvoy.mxt.registry.MxtAttachments;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

@EventBusSubscriber(Dist.CLIENT)
public final class ShieldRenderer {
    private static final ContextKey<List<Shell>> SHELLS = new ContextKey<>(Identifier.fromNamespaceAndPath(MiXianTu.MOD_ID, "energy_shields"));
    private static final Vertex[] SMALL = mesh(48), LARGE = mesh(160);

    private ShieldRenderer() {
    }

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        List<Shell> shells = new ArrayList<>();
        event.getRenderState().setRenderData(SHELLS, shells);
        ShieldAttachment data = event.getLevel().getExistingData(MxtAttachments.ENERGY_SHIELDS).orElse(null);
        if (data == null) return;
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (ShieldAttachment.Field field : data.fields()) {
            EnergyShield shield = field.shield().value();
            Vec3 center = field.origin();
            if (shield.follow()) {
                Player player = event.getLevel().getPlayerByUUID(field.owner());
                if (player == null) continue;
                center = player.getPosition(partial).add(player.getBoundingBox().getCenter().subtract(player.position()));
            }
            double d = shield.radius() * 2;
            if (!event.getFrustum().isVisible(AABB.ofSize(center, d, d, d))) continue;
            float damage = shield.cracks() && shield.durability() > 0 ? 1 - (float) field.remaining() / shield.durability() : 0;
            shells.add(new Shell(center, (float) shield.radius(), shield.color() | Math.round(255 * damage) << 24));
        }
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent.AfterTranslucentBlocks event) {
        LevelRenderState state = event.getLevelRenderState();
        List<Shell> shells = state.getRenderData(SHELLS);
        if (shells == null || shells.isEmpty()) return;
        // Ice and water have populated the terrain depth buffer. Sort both sides of all shells together.
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        VertexConsumer buffer = buffers.getBuffer(MxtRenderTypes.energyShield());
        for (Shell shell : shells) {
            Vec3 relative = shell.center.subtract(state.cameraRenderState.pos);
            for (Vertex v : shell.radius > 32 ? LARGE : SMALL) {
                buffer.addVertex((float) (relative.x + v.x * shell.radius), (float) (relative.y + v.y * shell.radius), (float) (relative.z + v.z * shell.radius))
                        .setUv(v.longitude, v.latitude).setColor(shell.color).setNormal(v.x, v.y, v.z);
            }
        }
        buffers.endBatch(MxtRenderTypes.energyShield());
    }

    private static Vertex[] mesh(int n) {
        Vertex[] vertices = new Vertex[n * n * 2];
        int index = 0;
        for (int y = 0; y < n / 2; y++)
            for (int x = 0; x < n; x++) {
                vertices[index++] = vertex(x, y, n);
                vertices[index++] = vertex(x, y + 1, n);
                vertices[index++] = vertex(x + 1, y + 1, n);
                vertices[index++] = vertex(x + 1, y, n);
            }
        return vertices;
    }

    private static Vertex vertex(int x, int y, int n) {
        double a = x * 2 * Math.PI / n, b = y * 2 * Math.PI / n - Math.PI / 2;
        return new Vertex((float) (Math.cos(a) * Math.cos(b)), (float) Math.sin(b), (float) (Math.sin(a) * Math.cos(b)), (float) a, (float) b);
    }

    private record Vertex(float x, float y, float z, float longitude, float latitude) {
    }

    private record Shell(Vec3 center, float radius, int color) {
    }
}
