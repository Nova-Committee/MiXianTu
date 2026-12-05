package com.iafenvoy.mxt.compat.ysm;

import com.iafenvoy.mxt.MiXianTu;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class YsmCultivationPlayback {
    private static final String ANIMATION = "mxt_cultivate";

    private enum Route {NONE, MAIN, EXTRA}

    private @Nullable Object installation;
    private @Nullable Object owner;
    private Route route = Route.NONE;
    private boolean signalled;
    private boolean unavailable;

    public boolean update(Player player, boolean cultivating) {
        if (this.unavailable) return false;
        if (!cultivating && !this.signalled) {
            this.owner = null;
            this.installation = null;
            this.route = Route.NONE;
            return false;
        }
        Bindings ysm = Bindings.INSTANCE;
        if (ysm == null) return false;
        try {
            Object actor = player.getExistingData(ysm.attachment()).orElse(null);
            Object installed = actor == null ? null : ysm.installation().invoke(actor);
            return this.update(ysm, actor, installed, cultivating);
        } catch (ReflectiveOperationException | LinkageError failure) {
            this.unavailable = true;
            MiXianTu.LOGGER.error("Could not switch the YSM cultivation animation", failure);
            return false;
        }
    }

    private boolean update(Bindings ysm, @Nullable Object actor, @Nullable Object installed, boolean cultivating)
            throws ReflectiveOperationException {
        if (installed != this.installation || actor != this.owner) {
            if (actor != null && actor == this.owner && this.signalled) {
                if (this.route == Route.EXTRA) ysm.stopCultivationExtra(actor);
                ysm.signal(actor, false);
            }
            this.owner = actor;
            this.installation = installed;
            this.route = actor == null || installed == null ? Route.NONE : ysm.route(actor);
            this.signalled = false;
        }
        if (this.route == Route.NONE || actor == null) return false;

        if (this.signalled != cultivating) {
            ysm.signal(actor, cultivating);
            this.signalled = cultivating;
        }
        if (this.route == Route.EXTRA) {
            if (!cultivating) ysm.stopCultivationExtra(actor);
            else if (!Boolean.TRUE.equals(ysm.playingExtra().invoke(actor))) ysm.playExtra().invoke(actor, ANIMATION);
        }
        return cultivating;
    }

    private record Bindings(AttachmentType<?> attachment, Method installation, Method findAnimation,
                            Method findController, Method states, Method animations, Method playExtra,
                            Method playingExtra, Method extraName, Method stopExtra, Method enqueue,
                            Object enter, Object exit) {
        private static final String YSM = "com.elfmcys.yesstevemodel.";
        private static final String EVALUATE = "OO0OoO00ooOOo0o00O000OoO";
        private static final @Nullable Bindings INSTANCE = load();

        private Route route(Object actor) throws ReflectiveOperationException {
            if (this.findAnimation.invoke(actor, ANIMATION) == null) return Route.NONE;
            Object main = this.findController.invoke(actor, "player.main");
            if (main != null) {
                for (Object state : ((Map<?, ?>) this.states.invoke(main)).values()) {
                    for (Object entry : (List<?>) this.animations.invoke(state)) {
                        if (ANIMATION.equals(((Pair<?, ?>) entry).getLeft())) return Route.MAIN;
                    }
                }
            }
            return Route.EXTRA;
        }

        private void signal(Object actor, boolean active) throws ReflectiveOperationException {
            this.enqueue.invoke(actor, active ? this.enter : this.exit, true, true, (Consumer<String>) _ -> {
            });
        }

        private void stopCultivationExtra(Object actor) throws ReflectiveOperationException {
            if (Boolean.TRUE.equals(this.playingExtra.invoke(actor)) && ANIMATION.equals(this.extraName.invoke(actor)))
                this.stopExtra.invoke(actor);
        }

        // Optional entry points in the YSM 2.6.5 client.
        private static @Nullable Bindings load() {
            if (!ModList.get().isLoaded("yes_steve_model")) return null;
            try {
                ClassLoader loader = YsmCultivationPlayback.class.getClassLoader();
                Class<?> mod = Class.forName(YSM + "YesSteveModel", false, loader);
                if (!Boolean.TRUE.equals(mod.getMethod("isAvailable").invoke(null))) return null;
                Class<?> actor = Class.forName(YSM + "O0OoOoO0oo0O00O0ooo0o0OO", false, loader);
                Class<?> parser = Class.forName(YSM + "oO0O00o0o0OO00ooO0000oO0", false, loader);
                Class<?> state = Class.forName(YSM + "O0ooOo00OooOo000o000OoO0", false, loader);
                Method compile = parser.getMethod(EVALUATE, String.class);
                Method controller = actor.getMethod("a_", String.class);
                return new Bindings((AttachmentType<?>) actor.getField(EVALUATE).get(null),
                        actor.getMethod("OOOOo000OOoo00O0o00oOOoO"),
                        actor.getMethod("Oo0o00OoooOoo00o00O00O0o", String.class), controller,
                        controller.getReturnType().getMethod("O0oo00O0OoooOOOO00ooO000"),
                        state.getMethod("Oo0o00OoooOoo00o00O00O0o"),
                        actor.getMethod("O0OoOoO0oo0O00O0ooo0o0OO", String.class),
                        actor.getMethod("ooooo0000O000o0o0OO0Oo0o"), actor.getMethod("Ooooo00oo0OooooO00o000O0"),
                        actor.getMethod("ooOo0O0OO0OoO00o0OooOOOo"),
                        actor.getMethod(EVALUATE, compile.getReturnType(), boolean.class, boolean.class, Consumer.class),
                        compile.invoke(null, "v.mxt_cultivating = 1;"), compile.invoke(null, "v.mxt_cultivating = 0;"));
            } catch (ReflectiveOperationException | LinkageError failure) {
                MiXianTu.LOGGER.error("The installed YSM does not expose the expected animation entry points", failure);
                return null;
            }
        }
    }
}
