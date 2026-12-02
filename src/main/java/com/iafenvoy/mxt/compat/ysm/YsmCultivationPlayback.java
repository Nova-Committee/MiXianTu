package com.iafenvoy.mxt.compat.ysm;

import com.iafenvoy.mxt.MiXianTu;
import com.zigythebird.playeranim.animation.AvatarAnimManager;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class YsmCultivationPlayback {
    private static final String ANIMATION = "mxt_cultivate";

    private @Nullable Object installation;
    private boolean hasCultivationAnimation;
    private @Nullable PalCultivationPose sentPose;
    private @Nullable AtomicBoolean applied;
    private boolean unavailable;

    public void update(Player player, @Nullable IAnimation layer) {
        if (this.unavailable) return;
        if (layer == null && this.sentPose == null) {
            this.installation = null;
            this.hasCultivationAnimation = false;
            return;
        }
        Bindings ysm = Bindings.INSTANCE;
        if (ysm == null) return;

        try {
            Object actor = player.getExistingData(ysm.attachment()).orElse(null);
            Object installed = actor == null ? null : ysm.installation().invoke(actor);
            if (installed != this.installation) {
                this.installation = installed;
                this.sentPose = null;
                this.applied = null;
                this.hasCultivationAnimation = installed != null && ysm.findAnimation().invoke(actor, ANIMATION) != null;
            }
            if (!this.hasCultivationAnimation || actor == null) return;

            // Only one changing pose can wait on a model outside the camera view.
            if (layer != null && this.applied != null && !this.applied.get()) return;
            PalCultivationPose pose = null;
            if (layer != null) {
                AvatarAnimManager manager = PlayerAnimationAccess.getPlayerAnimManager(player);
                manager.handleAnimations(0.0F, false, false);
                if (layer.isActive()) pose = PalCultivationPose.sample(layer);
            }
            if (Objects.equals(this.sentPose, pose)) return;
            String script = pose == null ? "v.mxt_cultivating = 0;" : pose.assignments();
            Object expression = ysm.compile().invoke(null, script);
            AtomicBoolean applied = new AtomicBoolean();
            // YSM evaluates the assignment in this actor's scope before its controllers.
            ysm.enqueue().invoke(actor, expression, true, true, (Consumer<String>) _ -> applied.set(true));
            this.sentPose = pose;
            this.applied = pose == null ? null : applied;
        } catch (ReflectiveOperationException | LinkageError failure) {
            this.unavailable = true;
            MiXianTu.LOGGER.debug("Could not update the YSM cultivation pose", failure);
        }
    }

    private record Bindings(AttachmentType<?> attachment, Method installation, Method findAnimation, Method compile,
                            Method enqueue) {
        private static final String YSM = "com.elfmcys.yesstevemodel.";
        private static final String EVALUATE = "OO0OoO00ooOOo0o00O000OoO";
        private static final @Nullable Bindings INSTANCE = load();

        // The YSM 2.6.5 client-side Molang command uses these optional entry points.
        private static @Nullable Bindings load() {
            if (!ModList.get().isLoaded("yes_steve_model")) return null;
            try {
                ClassLoader loader = YsmCultivationPlayback.class.getClassLoader();
                Class<?> mod = Class.forName(YSM + "YesSteveModel", false, loader);
                if (!Boolean.TRUE.equals(mod.getMethod("isAvailable").invoke(null))) return null;
                Class<?> actor = Class.forName(YSM + "O0OoOoO0oo0O00O0ooo0o0OO", false, loader);
                Class<?> parser = Class.forName(YSM + "oO0O00o0o0OO00ooO0000oO0", false, loader);
                Method compile = parser.getMethod(EVALUATE, String.class);
                return new Bindings((AttachmentType<?>) actor.getField(EVALUATE).get(null),
                        actor.getMethod("OOOOo000OOoo00O0o00oOOoO"),
                        actor.getMethod("Oo0o00OoooOoo00o00O00O0o", String.class), compile,
                        actor.getMethod(EVALUATE, compile.getReturnType(), boolean.class, boolean.class, Consumer.class));
            } catch (ReflectiveOperationException | LinkageError failure) {
                MiXianTu.LOGGER.error("The installed YSM does not expose the expected animation entry points", failure);
                return null;
            }
        }
    }
}
