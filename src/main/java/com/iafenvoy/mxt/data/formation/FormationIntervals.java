package com.iafenvoy.mxt.data.formation;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;
import org.jspecify.annotations.NonNull;

import java.util.Locale;

public final class FormationIntervals {
    public static final int TICK = 10;
    public static final int PERIOD = 20;
    public static final int MAX_TICKS = 24000;
    public static final Codec<Integer> CODEC = Codec.intRange(1, MAX_TICKS);

    public enum Origin implements StringRepresentable {
        WORLD, ACTIVATION;

        public static final Codec<Origin> CODEC = StringRepresentable.fromEnum(Origin::values);

        @Override
        public @NonNull String getSerializedName() {
            return this.name().toLowerCase(Locale.ROOT);
        }

        public boolean due(int interval, long time, long start) {
            return this == WORLD ? time % interval == 0 : time > start && (time - start) % interval == 0;
        }

        public long next(int interval, long time, long start) {
            long base = this == WORLD ? 0 : start;
            if (this == ACTIVATION && time < start) return start + interval;
            return time + interval - Math.floorMod(time - base, interval);
        }
    }

    public static boolean due(int intervalTicks, long gameTime) {
        return gameTime % intervalTicks == 0L;
    }

    public static boolean beatDue(long gameTime) {
        return gameTime % TICK == 0L;
    }

    public static boolean periodDue(long gameTime) {
        return gameTime % PERIOD == 0L;
    }

    private FormationIntervals() {
    }
}
