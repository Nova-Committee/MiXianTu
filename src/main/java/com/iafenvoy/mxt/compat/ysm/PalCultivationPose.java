package com.iafenvoy.mxt.compat.ysm;

import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.math.BigDecimal;

public record PalCultivationPose(Vec3 body, Limb rightArm, Limb leftArm, Limb rightLeg, Limb leftLeg) {
    public static PalCultivationPose sample(IAnimation layer) {
        Vector3f body = layer.get3DTransform("body").position;
        return new PalCultivationPose(new Vec3(body.x, body.y, body.z),
                Limb.sample(layer.get3DTransform("right_arm")), Limb.sample(layer.get3DTransform("left_arm")),
                Limb.sample(layer.get3DTransform("right_leg")), Limb.sample(layer.get3DTransform("left_leg")));
    }

    public String assignments() {
        StringBuilder expression = new StringBuilder();
        append(expression, "body_x", this.body.x);
        append(expression, "body_y", this.body.y);
        append(expression, "body_z", this.body.z);
        this.rightArm.appendTo(expression, "right_arm");
        this.leftArm.appendTo(expression, "left_arm");
        this.rightLeg.appendTo(expression, "right_leg");
        this.leftLeg.appendTo(expression, "left_leg");
        return expression.append("v.mxt_cultivating = 1;").toString();
    }

    private static void append(StringBuilder expression, String variable, double value) {
        // The YSM 2.x Molang lexer expects decimals without an exponent.
        String decimal = Double.isFinite(value) ? BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() : "0";
        expression.append("v.mxt_").append(variable).append(" = ").append(decimal).append("; ");
    }

    public record Limb(float x, float y, float z, float bend) {
        @SuppressWarnings("removal") // PAL's authored joint bend is in radians.
        private static Limb sample(PlayerAnimBone bone) {
            return new Limb(degrees(bone.rotation.x), degrees(bone.rotation.y), degrees(bone.rotation.z), degrees(bone.bend));
        }

        private static float degrees(float radians) {
            return (float) Math.toDegrees(radians);
        }

        private void appendTo(StringBuilder expression, String prefix) {
            append(expression, prefix + "_x", this.x);
            append(expression, prefix + "_y", this.y);
            append(expression, prefix + "_z", this.z);
            append(expression, prefix + "_bend", this.bend);
        }
    }
}
