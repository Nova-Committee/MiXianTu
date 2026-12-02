package com.iafenvoy.mxt.render.entity;

import com.iafenvoy.mxt.api.MountRenderContext;
import com.iafenvoy.mxt.api.MountRenderState;
import com.iafenvoy.mxt.data.ability.render.MountPose;
import com.iafenvoy.mxt.data.ability.render.MountRender;
import com.iafenvoy.mxt.data.ability.render.builtin.ItemMountRender;
import com.iafenvoy.mxt.data.ability.type.FlightDisplay;
import com.iafenvoy.mxt.data.ability.type.MountAbilityType;
import com.iafenvoy.mxt.entity.FlyingSwordEntity;
import com.iafenvoy.mxt.render.entity.state.FlyingSwordRenderState;
import com.iafenvoy.mxt.render.mount.MountContext;
import com.iafenvoy.mxt.render.mount.MountRenderers;
import com.iafenvoy.mxt.render.mount.MountRenderers.Resolved;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider.Context;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NonNull;

import java.util.Optional;

/**
 * The one renderer the entity type is registered with, and therefore the only place a mount's look can be decided:
 * vanilla maps one entity type to one renderer, so "a model per artifact" has to be a choice made inside this class.
 *
 * <p>It poses the body and picks a renderer out of the definition; the drawing itself belongs to that renderer, so
 * the default look, a GeckoLib model and an addon's own renderer are three registrations rather than three code
 * paths here.
 */
public class FlyingSwordRenderer extends EntityRenderer<FlyingSwordEntity, FlyingSwordRenderState> {
    public FlyingSwordRenderer(Context context) {
        super(context);
        this.shadowRadius = 0.4F;
    }

    @Override
    public @NonNull FlyingSwordRenderState createRenderState() {
        return new FlyingSwordRenderState();
    }

    @Override
    public void extractRenderState(@NonNull FlyingSwordEntity entity, @NonNull FlyingSwordRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.yRot = entity.getYRot(partialTicks);
        state.xRot = entity.getXRot(partialTicks);
        ItemStack visual = entity.visual();
        if (visual.isEmpty()) {
            state.renderer = null;
            state.context = null;
            state.rendererState = null;
            return;
        }
        // The definition is cached on the entity by the stack it carries, and light comes from the renderer: the
        // render state's own field is only filled in after this method returns.
        MountAbilityType mount = entity.mountDefinition().orElse(null);
        MountRender definition = mount == null ? ItemMountRender.INSTANCE : mount.render();
        Optional<FlightDisplay> display = mount == null ? Optional.empty() : mount.display();
        // Position, not rotation: the server owns the movement and the client interpolates towards it, so a driver
        // looking around must not read as flying (see MountPose).
        Vec3 moved = entity.position().subtract(entity.oldPosition());
        int riders = entity.getPassengers().size();
        state.context = new MountContext(visual, entity, display, state.yRot, state.xRot, state.partialTick,
                this.getPackedLightCoords(entity, partialTicks),
                MountPose.motion(moved.horizontalDistance(), moved.y), MountPose.crew(riders), riders);
        Resolved<?> renderer = MountRenderers.resolve(definition);
        state.renderer = renderer;
        state.rendererState = renderer.extract(state.context);
    }

    @Override
    public void submit(FlyingSwordRenderState state, @NonNull PoseStack poseStack, @NonNull SubmitNodeCollector collector,
                       @NonNull CameraRenderState camera) {
        Resolved<?> renderer = state.renderer;
        MountRenderContext context = state.context;
        MountRenderState scratch = state.rendererState;
        if (renderer != null && context != null && scratch != null) {
            poseStack.pushPose();
            // Only the yaw: a declared display is authored in the yaw-turned frame, so the pitch belongs to the
            // renderer together with everything inside it.
            poseStack.mulPose(Axis.YP.rotationDegrees(-state.yRot));
            renderer.submit(context, scratch, poseStack, collector, camera);
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }

    // A carried item model can be several blocks wide while the collision box is a fraction of that, so culling on the
    // box would pop the mount out of view while it is still on screen.
    @Override
    protected boolean affectedByCulling(@NonNull FlyingSwordEntity entity) {
        return false;
    }
}
