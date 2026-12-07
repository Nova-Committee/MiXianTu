package com.iafenvoy.mxt.render.animation;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import com.zigythebird.bendable_cuboids.impl.compatibility.PlayerBendHelper;
import com.zigythebird.playeranim.animation.PlayerAnimResources;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.util.RenderUtil;
import com.zigythebird.playeranimcore.animation.Animation;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.animation.HumanoidAnimationController;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import com.zigythebird.playeranimcore.enums.PlayState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.slf4j.Logger;

public record NpcCultivationPose(PlayerAnimBone root, PlayerAnimBone head, PlayerAnimBone torso,
                                 PlayerAnimBone rightArm,
                                 PlayerAnimBone leftArm, PlayerAnimBone rightLeg, PlayerAnimBone leftLeg) {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static @Nullable Animation previous;
    private static @Nullable NpcCultivationPose pose;

    // The shared cultivation clip holds a static pose. Re-sample only when PAL publishes a new resource.
    public static @Nullable NpcCultivationPose current() {
        Animation animation = PlayerAnimResources.getAnimationOptional(CultivationAnimationController.ANIMATION_ID).orElse(null);
        if (animation == previous) return pose;
        previous = animation;
        if (animation == null) {
            pose = null;
        } else {
            pose = null;
            try {
                // The shared static clip needs no Avatar. Avatar-dependent Molang is a player-only path.
                PlayerAnimationController controller = new PlayerAnimationController(null, (_, _, _) -> PlayState.STOP);
                controller.triggerAnimation(animation);
                AnimationData data = new AnimationData(0.0F, 0.0F, false);
                controller.tick(data);
                controller.setupAnim(data);
                pose = new NpcCultivationPose(sample(controller, "body"), sample(controller, "head"), sample(controller, "torso"),
                        sample(controller, "right_arm"), sample(controller, "left_arm"),
                        sample(controller, "right_leg"), sample(controller, "left_leg"));
            } catch (RuntimeException exception) {
                LOGGER.warn("Could not sample the shared cultivation pose for NPCs", exception);
            }
        }
        return pose;
    }

    public void applyRoot(PoseStack poses) {
        // The living renderer has already flipped Y. PAL's body transform rotates around the waist.
        Vector3f position = this.root.position;
        poses.translate(position.x / 16.0F, -position.y / 16.0F - 0.75F, position.z / 16.0F);
        RenderUtil.rotateMatrixAroundBone(poses, this.root);
        Vector3f scale = this.root.scale;
        poses.scale(scale.x, scale.y, scale.z);
        poses.translate(0.0F, 0.75F, 0.0F);
    }

    private static PlayerAnimBone sample(HumanoidAnimationController controller, String name) {
        PlayerAnimBone bone = new PlayerAnimBone(name);
        bone.setToInitialPose();
        controller.get3DTransform(bone);
        return bone;
    }

    public static void apply(HumanoidModel<?> model, @Nullable NpcCultivationPose pose) {
        apply(model.head, model.hat, pose == null ? null : pose.head);
        apply(model.body, model.body.getChild("jacket"), pose == null ? null : pose.torso);
        apply(model.rightArm, model.rightArm.getChild("right_sleeve"), pose == null ? null : pose.rightArm);
        apply(model.leftArm, model.leftArm.getChild("left_sleeve"), pose == null ? null : pose.leftArm);
        apply(model.rightLeg, model.rightLeg.getChild("right_pants"), pose == null ? null : pose.rightLeg);
        apply(model.leftLeg, model.leftLeg.getChild("left_pants"), pose == null ? null : pose.leftLeg);
    }

    @SuppressWarnings("removal")
    private static void apply(ModelPart base, ModelPart overlay, @Nullable PlayerAnimBone bone) {
        if (bone == null) {
            PlayerBendHelper.resetBend(base);
            PlayerBendHelper.resetBend(overlay);
            return;
        }
        RenderUtil.translatePartToBone(base, bone, base.getInitialPose());
        PlayerBendHelper.bend(base, bone.bend);
        PlayerBendHelper.bend(overlay, bone.bend);
    }
}
