package com.iafenvoy.mxt.screen.profiling;

import com.iafenvoy.mxt.screen.aui.AuiStyles;
import com.iafenvoy.saturn.profiling.Profiler;
import com.iafenvoy.saturn.profiling.ProfilerSource;
import com.iafenvoy.saturn.profiling.ProfilerWindowSnapshot;

import java.awt.*;

public final class ProfilerChart {
    private static final int HEIGHT = 32;

    private ProfilerChart() {
    }

    public static void draw(Graphics2D graphics, int bitmapWidth, int bitmapHeight,
                            ProfilerWindowSnapshot.Producer producer, ProfilerSource source, double ceiling, AuiStyles.Palette palette) {
        // Canvas.renderOperation supplies device-pixel coordinates.
        graphics.scale((double) bitmapWidth / Profiler.WINDOW_TICKS, (double) bitmapHeight / HEIGHT);
        int baseline = HEIGHT - 1;
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        // Replace every pixel so sorting cannot retain the previous row's chart.
        graphics.setComposite(AlphaComposite.Src);
        graphics.setColor(new Color(palette.surface(), true));
        graphics.fillRect(0, 0, Profiler.WINDOW_TICKS, HEIGHT);
        graphics.setComposite(AlphaComposite.SrcOver);
        graphics.setColor(new Color(palette.muted(), true));
        graphics.fillRect(0, 0, 1, HEIGHT);
        graphics.fillRect(0, baseline, Profiler.WINDOW_TICKS, 1);
        int offset = Profiler.WINDOW_TICKS - producer.sampleCount();
        for (int tick = 0; tick < producer.sampleCount(); tick++) {
            if (!producer.complete(tick)) {
                graphics.setColor(new Color(palette.purple(), true));
                graphics.fillRect(offset + tick, 0, 1, 2);
                continue;
            }
            long nanos = producer.nanos(tick, source);
            int height = (int) Math.min(baseline, Math.ceil(nanos / (ceiling * 1_000_000D) * baseline));
            graphics.setColor(new Color(nanos >= 50_000_000L ? palette.red() : nanos >= 10_000_000L ? palette.gold() : palette.green(), true));
            if (height > 0) graphics.fillRect(offset + tick, baseline - height, 1, height);
        }
    }
}
