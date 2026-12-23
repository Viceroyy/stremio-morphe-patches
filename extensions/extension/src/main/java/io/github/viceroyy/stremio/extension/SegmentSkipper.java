package io.github.viceroyy.stremio.extension;

import io.github.viceroyy.stremio.extension.bridge.PlayerEngine;
import io.github.viceroyy.stremio.extension.segments.Segment;
import io.github.viceroyy.stremio.extension.ui.Overlay;

import java.util.Locale;

/** Skips the segment at the current position. */
final class SegmentSkipper {
    /** Never seek for a sliver of a segment. */
    private static final double MIN_REMAINING_S = 0.5;
    /** Lands the timer just past the start of a segment. */
    private static final int TIMER_SLACK_MS = 4;

    private SegmentSkipper() {
    }

    /**
     * @param duration In seconds, or 0 when unknown.
     * @return Milliseconds until the next check: {@code interval}, or less when a segment starts before then.
     */
    static long check(PlayerEngine engine, NowPlaying video, Settings settings, double duration, int interval) {
        if (video.segments.isEmpty() || !engine.patch_isPlaying()) return interval;

        double time = PlaybackSession.position(engine);
        double upcoming = Double.POSITIVE_INFINITY;
        for (Segment segment : video.segments) {
            if (!settings.skip.contains(segment.category) || video.skipped.contains(segment)) continue;
            double end = duration > 0 ? Math.min(segment.end, duration) : segment.end;
            // A segment without an end waits until the duration is known.
            if (Double.isInfinite(end) || time >= end - MIN_REMAINING_S) continue;
            if (time < segment.start) {
                upcoming = Math.min(upcoming, segment.start);
                continue;
            }

            video.skipped.add(segment);
            PlaybackSession.seek(engine, end);
            Overlay.showToast(segment.category.label + " skipped",
                    formatTime(segment.start) + " → " + formatTime(end) + " · " + segment.source,
                    segment.category.color,
                    () -> {
                        if (PlaybackSession.engine() == engine) PlaybackSession.seek(engine, time);
                    });
            return interval;
        }

        float speed = engine.patch_getSpeed();
        double wait = (upcoming - time) * 1000 / (speed > 0 ? speed : 1);
        return wait < interval ? (long) wait + TIMER_SLACK_MS : interval;
    }

    /** {@code m:ss}, or {@code h:mm:ss} from an hour. */
    private static String formatTime(double seconds) {
        long total = Math.max(0, Math.round(seconds));
        long hours = total / 3600;
        long minutes = total / 60 % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, total % 60)
                : String.format(Locale.ROOT, "%d:%02d", minutes, total % 60);
    }
}
