package com.iafenvoy.mxt.render.entity;

import com.iafenvoy.mxt.entity.OfflineCultivatorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.PlayerSkinRenderCache;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jspecify.annotations.NonNull;

public final class OfflineCultivatorRenderer extends LivingEntityRenderer<OfflineCultivatorEntity, OfflineCultivatorRenderer.State, HumanoidModel<OfflineCultivatorRenderer.State>> {
    // AvatarRenderState is routed to the vanilla player renderer during submission.
    public static final class State extends HumanoidRenderState {
        private Identifier texture;
    }

    private final PlayerSkinRenderCache skins;

    public OfflineCultivatorRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)) {
            @Override
            public void setupAnim(@NonNull State state) {
                super.setupAnim(state);
                this.leftLeg.xRot = this.rightLeg.xRot = -Mth.HALF_PI;
                this.leftLeg.zRot = this.rightLeg.zRot = 0;
            }
        }, 0.4F);
        this.skins = context.getPlayerSkinRenderCache();
    }

    @Override
    public @NonNull State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(@NonNull OfflineCultivatorEntity entity, @NonNull State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.texture = this.skins.getOrDefault(entity.getProfile()).playerSkin().body().texturePath();
        state.isPassenger = true;
    }

    @Override
    protected void setupRotations(@NonNull State state, PoseStack pose, float bodyRot, float scale) {
        // The hip pivot is 12 pixels above the feet. Horizontal legs extend 2 pixels below it.
        pose.translate(0, -10.0F / 16, 0);
        super.setupRotations(state, pose, bodyRot, scale);
    }

    @Override
    public @NonNull Identifier getTextureLocation(State state) {
        return state.texture;
    }
}
