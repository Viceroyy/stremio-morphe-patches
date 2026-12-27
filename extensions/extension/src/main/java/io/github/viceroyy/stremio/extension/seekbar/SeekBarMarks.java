package io.github.viceroyy.stremio.extension.seekbar;

import android.content.Context;

import io.github.viceroyy.stremio.extension.PlaybackSession;
import io.github.viceroyy.stremio.extension.Settings;
import io.github.viceroyy.stremio.extension.bridge.ComposeComposer;
import io.github.viceroyy.stremio.extension.segments.Category;
import io.github.viceroyy.stremio.extension.segments.Segment;
import io.github.viceroyy.stremio.extension.ui.Overlay;

import java.util.Arrays;
import java.util.List;

/**
 * Colors the segments on the seek bar. The app already has a composable for its own segments, so
 * that one draws the marks too, and only its color is replaced. Runs on the main thread, where the
 * app composes.
 */
public final class SeekBarMarks {
    private static final int GROUP_KEY = 0x5AE11A4C;
    private static final int SKIPPED_ALPHA = 0xE6000000; // 90 %
    private static final int IGNORED_ALPHA = 0x59000000; // 35 %
    private static final float MIN_WIDTH_PX = 2;

    /** In pixels. */
    private static float trackWidth;

    // The marks last composed, by index.
    private static float[] starts = new float[8];
    private static float[] widths = new float[8];
    private static int[] colors = new int[8];
    private static int count;

    private SeekBarMarks() {
    }

    /** Injection point. Called while the seek bar composes, before {@link #compose}. */
    public static void setTrackWidth(float pixels) {
        trackWidth = pixels;
    }

    /**
     * Injection point. Called while the seek bar composes, between its progress and its thumb. Below the
     * progress, the marks would only show where the video is neither played nor buffered.
     */
    public static void compose(ComposeComposer composer) {
        composer.patch_startReplaceGroup(GROUP_KEY);
        measure();
        for (int i = 0; i < count; i++) {
            // The composable skips when its place is unchanged, so a new color needs a new group.
            composer.patch_startReplaceGroup(colors[i]);
            composer.patch_seekBarSegment(starts[i], widths[i]);
            composer.patch_endReplaceGroup();
        }
        composer.patch_endReplaceGroup();
    }

    /**
     * Injection point. The Compose color of a segment.
     *
     * @param color The app's color, for its own segments.
     */
    public static long color(float start, float width, long color) {
        for (int i = 0; i < count; i++) {
            // Compose packs sRGB colors as ARGB in the upper half.
            if (starts[i] == start && widths[i] == width) return (long) colors[i] << 32;
        }
        return color;
    }

    private static void measure() {
        count = 0;
        double duration = PlaybackSession.duration();
        Context context = Overlay.activity();
        List<Segment> segments = PlaybackSession.segments();
        if (segments.isEmpty() || duration <= 0 || context == null) return;

        Settings settings = Settings.get(context);
        for (int i = 0; i < segments.size(); i++) {
            Segment segment = segments.get(i);
            // Timings from another cut of the episode can run past the end of this one.
            if (segment.start >= duration) continue;
            if (count == starts.length) {
                starts = Arrays.copyOf(starts, count * 2);
                widths = Arrays.copyOf(widths, count * 2);
                colors = Arrays.copyOf(colors, count * 2);
            }
            float start = (float) (Math.max(0, segment.start) / duration) * trackWidth;
            float end = (float) (Math.min(segment.end, duration) / duration) * trackWidth;
            starts[count] = start;
            widths[count] = Math.max(MIN_WIDTH_PX, end - start);
            colors[count] = colorOf(segment.category, settings.skip.contains(segment.category));
            count++;
        }
    }

    private static int colorOf(Category category, boolean skipped) {
        return category.color & 0x00FFFFFF | (skipped ? SKIPPED_ALPHA : IGNORED_ALPHA);
    }
}
