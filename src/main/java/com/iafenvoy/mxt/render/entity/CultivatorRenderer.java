package com.iafenvoy.mxt.render.entity;

import com.iafenvoy.mxt.data.npc.NpcAppearance;
import com.iafenvoy.mxt.data.npc.NpcAppearance.Slot;
import com.iafenvoy.mxt.entity.CultivatorEntity;
import com.iafenvoy.mxt.render.animation.NpcCultivationPose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.HumanoidModel.ArmPose;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NonNull;

import java.util.EnumMap;
import java.util.Map;

public final class CultivatorRenderer extends LivingEntityRenderer<CultivatorEntity, CultivatorRenderer.State, HumanoidModel<CultivatorRenderer.State>> {
    private final HumanoidModel<State> wide;
    private final HumanoidModel<State> slim;

    public CultivatorRenderer(EntityRendererProvider.Context context) {
        super(context, new NpcModel(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
        this.wide = this.model;
        this.slim = new NpcModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        HumanoidArmorLayer<State, HumanoidModel<State>, NpcModel> wideArmor = new HumanoidArmorLayer<>(this,
                ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), part -> new NpcModel(part, false)),
                context.getEquipmentRenderer());
        HumanoidArmorLayer<State, HumanoidModel<State>, NpcModel> slimArmor = new HumanoidArmorLayer<>(this,
                ArmorModelSet.bake(ModelLayers.PLAYER_SLIM_ARMOR, context.getModelSet(), part -> new NpcModel(part, true)),
                context.getEquipmentRenderer());
        this.addLayer(new RenderLayer<>(this) {
            @Override
            public void submit(@NonNull PoseStack poses, @NonNull SubmitNodeCollector collector, int light,
                               @NonNull State state, float yaw, float pitch) {
                (state.slim ? slimArmor : wideArmor).submit(poses, collector, light, state, yaw, pitch);
            }
        });
        this.addLayer(new ItemInHandLayer<>(this));
        this.addLayer(new RenderLayer<>(this) {
            @Override
            public void submit(@NonNull PoseStack poses, @NonNull SubmitNodeCollector collector, int light,
                               @NonNull State state, float yaw, float pitch) {
                for (Map.Entry<Slot, ItemStackRenderState> entry : state.accessories.entrySet()) {
                    Slot slot = entry.getKey();
                    poses.pushPose();
                    HumanoidModel<State> model = this.getParentModel();
                    if (slot == Slot.HEAD) model.head.translateAndRotate(poses);
                    else model.body.translateAndRotate(poses);
                    switch (slot) {
                        case HEAD -> poses.translate(0.0D, -0.47D, 0.0D);
                        case CHEST -> poses.translate(0.0D, 0.29D, -0.16D);
                        case WAIST -> poses.translate(0.20D, 0.63D, -0.16D);
                        case BACK -> poses.translate(0.0D, 0.31D, 0.16D);
                    }
                    poses.mulPose(Axis.ZP.rotationDegrees(180.0F));
                    poses.scale(0.38F, 0.38F, 0.38F);
                    entry.getValue().submit(poses, collector, light, getOverlayCoords(state, 0.0F), state.outlineColor);
                    poses.popPose();
                }
            }
        });
    }

    @Override
    public @NonNull State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(@NonNull CultivatorEntity entity, @NonNull State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTick, this.itemModelResolver);
        state.leftArmPose = armPose(entity, entity.getMainArm() == HumanoidArm.LEFT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        state.rightArmPose = armPose(entity, entity.getMainArm() == HumanoidArm.RIGHT ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
        NpcAppearance appearance = entity.appearance();
        state.slim = appearance.slim();
        state.texture = CultivatorSkins.resolve(appearance);
        state.cultivation = entity.isSeatedCultivating() ? NpcCultivationPose.current() : null;
        state.accessories.clear();
        appearance.accessories().forEach((slot, id) -> {
            if (slot == Slot.HEAD && !state.headEquipment.isEmpty() || slot == Slot.CHEST && !state.chestEquipment.isEmpty()
                    || slot == Slot.WAIST && !state.legsEquipment.isEmpty() || slot == Slot.BACK && !state.chestEquipment.isEmpty())
                return;
            Identifier definition = id.withPrefix("items/npc/").withSuffix(".json");
            if (Minecraft.getInstance().getResourceManager().getResource(definition).isEmpty()) return;
            ItemStack visual = new ItemStack(Items.PAPER);
            visual.set(DataComponents.ITEM_MODEL, id.withPrefix("npc/"));
            ItemStackRenderState item = new ItemStackRenderState();
            this.itemModelResolver.updateForLiving(item, visual, ItemDisplayContext.FIXED, entity);
            state.accessories.put(slot, item);
        });
    }

    @Override
    public void submit(@NonNull State state, @NonNull PoseStack pose, @NonNull SubmitNodeCollector collector,
                       @NonNull CameraRenderState camera) {
        this.model = state.slim ? this.slim : this.wide;
        super.submit(state, pose, collector, camera);
    }

    @Override
    protected void scale(@NonNull State state, @NonNull PoseStack poses) {
        NpcCultivationPose cultivation = state.cultivation;
        if (cultivation != null) cultivation.applyRoot(poses);
        poses.scale(0.9375F, 0.9375F, 0.9375F);
    }

    @Override
    public @NonNull Identifier getTextureLocation(@NonNull State state) {
        return state.texture;
    }

    private static ArmPose armPose(CultivatorEntity entity, InteractionHand hand) {
        ItemStack stack = entity.getItemInHand(hand);
        if (stack.isEmpty()) return ArmPose.EMPTY;
        if (entity.isUsingItem() && entity.getUsedItemHand() == hand)
            return switch (stack.getUseAnimation()) {
                case BLOCK -> ArmPose.BLOCK;
                case BOW -> ArmPose.BOW_AND_ARROW;
                case TRIDENT -> ArmPose.THROW_TRIDENT;
                case CROSSBOW -> ArmPose.CROSSBOW_CHARGE;
                case SPYGLASS -> ArmPose.SPYGLASS;
                case TOOT_HORN -> ArmPose.TOOT_HORN;
                case BRUSH -> ArmPose.BRUSH;
                case SPEAR -> ArmPose.SPEAR;
                default -> ArmPose.ITEM;
            };
        return !entity.swinging && stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)
                ? ArmPose.CROSSBOW_HOLD : ArmPose.ITEM;
    }

    // The dispatcher routes every AvatarRenderState to a player renderer.
    static final class State extends HumanoidRenderState {
        private boolean slim;
        private Identifier texture = Identifier.fromNamespaceAndPath("mxt", "textures/entity/cultivator/fallback.png");
        private @Nullable NpcCultivationPose cultivation;
        private final Map<Slot, ItemStackRenderState> accessories = new EnumMap<>(Slot.class);
    }

    private static final class NpcModel extends HumanoidModel<State> {
        private final boolean slim;

        private NpcModel(ModelPart root, boolean slim) {
            super(root, RenderTypes::entityTranslucent);
            this.slim = slim;
        }

        @Override
        public void setupAnim(@NonNull State state) {
            super.setupAnim(state);
            NpcCultivationPose.apply(this, state.cultivation);
        }

        @Override
        public void translateToHand(@NonNull HumanoidRenderState state, @NonNull HumanoidArm arm, @NonNull PoseStack poses) {
            this.root().translateAndRotate(poses);
            if (this.slim) poses.translate(arm == HumanoidArm.RIGHT ? 0.5F / 16.0F : -0.5F / 16.0F, 0.0F, 0.0F);
            this.getArm(arm).translateAndRotate(poses);
        }
    }
}
