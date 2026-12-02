package com.iafenvoy.mxt.probe.cultivation;

import com.iafenvoy.mxt.compat.ysm.PalCultivationPose;
import com.iafenvoy.mxt.probe.Probe;
import com.iafenvoy.mxt.probe.ProbeContext;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class YsmCultivationProbes {
    private YsmCultivationProbes() {
    }

    public static List<Probe> probes() {
        return List.of(Probe.of("cultivation/ysm_pose", YsmCultivationProbes::pose));
    }

    @SuppressWarnings("removal")
    private static void pose(ProbeContext context) {
        IAnimation pal = new IAnimation() {
            @Override
            public boolean isActive() {
                return true;
            }

            @Override
            public void get3DTransform(PlayerAnimBone bone) {
                switch (bone.name) {
                    case "body" -> bone.position.set(0.00001F, -10, 2);
                    case "right_arm" -> bone.rotation.y = (float) Math.toRadians(-45);
                    case "left_arm" -> bone.bend = (float) Math.toRadians(-45);
                    case "right_leg" -> bone.rotation.z = (float) Math.toRadians(-90);
                    case "left_leg" -> bone.bend = (float) Math.toRadians(135);
                }
            }
        };
        PalCultivationPose pose = PalCultivationPose.sample(pal);
        context.expect("root uses model units", pose.body(), new Vec3(0.00001F, -10, 2));
        context.expect("right upper arm in degrees", pose.rightArm().y(), -45F);
        context.expect("left elbow in degrees", pose.leftArm().bend(), -45F);
        context.expect("right hip in degrees", pose.rightLeg().z(), -90F);
        context.expect("left knee in degrees", pose.leftLeg().bend(), 135F);
        String script = pose.assignments();
        String bodyX = script.substring("v.mxt_body_x = ".length(), script.indexOf(';'));
        context.check("small position uses a plain decimal", bodyX.matches("0\\.0+[1-9][0-9]*"));
        context.expect("serialized small position", Float.parseFloat(bodyX), 0.00001F);
        context.expect("full pose plus activation flag", script.split(";").length, 20);
        context.check("set the flag after writing the pose", script.endsWith("v.mxt_cultivating = 1;"));
    }
}
