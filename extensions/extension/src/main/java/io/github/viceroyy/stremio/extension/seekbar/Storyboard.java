package io.github.viceroyy.stremio.extension.seekbar;

import android.graphics.Bitmap;

import java.util.BitSet;

/**
 * Finds the frame to show for a time on the seek bar.
 *
 * <p>Every decoded frame is also kept as a small thumbnail, in one of {@link #SLOTS} slots across
 * the video. A new time first shows the nearest thumbnail at once, and the sharp frame replaces it
 * once decoded. While the card shows and its frame is there, the slots around it are filled, then a
 * coarse grid over the whole video, one keyframe at a time. Nothing is decoded while the card is
 * hidden. Used on the main thread only.
 */
final class Storyboard implements FrameGrabber.Callback {
    interface Listener {
        /** @param near Whether the frame is close enough to the wanted time to pass for it. */
        void onFrame(Bitmap frame, boolean near);

        void onFailed();
    }

    private static final int SLOTS = 120;
    /** Slots filled on each side of the wanted time. */
    private static final int FILL_NEIGHBORS = 4;
    /** Then every so many slots. */
    private static final int FILL_GRID = 8;
    /** Slots a placeholder may come from. With the grid filled, every time has one. */
    private static final int PLACEHOLDER_REACH = FILL_GRID / 2;
    /** Closer times reuse the frame on screen. */
    private static final double STEP_S = 1;
    /** Frames that may be missing in a row before the stream counts as undecodable. */
    private static final int MAX_MISSES = 3;

    private final FrameGrabber grabber;
    private final Listener listener;
    private final double slotSeconds;

    private final Bitmap[] thumbnails = new Bitmap[SLOTS];
    private final double[] times = new double[SLOTS];
    /** Slots that were decoded or have no frame, so none is tried twice. */
    private final BitSet tried = new BitSet(SLOTS);

    private double wanted = Double.NaN;
    /** True as well until the stream is open, so the first frame is the one wanted by then. */
    private boolean decoding = true;
    private double requested;
    private int misses;
    /** Time of the frame on screen. */
    private double shown = Double.NaN;
    private boolean sharp;

    Storyboard(String source, double duration, Listener listener) {
        this.listener = listener;
        slotSeconds = duration / SLOTS;
        grabber = new FrameGrabber(source, this);
    }

    void want(double time) {
        if (time == wanted) return;
        wanted = time;
        showPlaceholder();
        pump();
    }

    /** Stops decoding until the next {@link #want}. What is there is kept. */
    void pause() {
        wanted = Double.NaN;
    }

    void release() {
        wanted = Double.NaN;
        grabber.release();
    }

    @Override
    public void onReady() {
        decoding = false;
        pump();
    }

    @Override
    public void onFrame(Bitmap frame, Bitmap thumbnail) {
        decoding = false;
        if (frame == null) {
            if (++misses >= MAX_MISSES) {
                listener.onFailed();
                return;
            }
            // There is no better frame for this time.
            if (isWanted(requested)) {
                shown = requested;
                sharp = true;
            }
        } else {
            misses = 0;
            int slot = slotOf(requested);
            thumbnails[slot] = thumbnail;
            times[slot] = requested;
            if (isWanted(requested)) {
                shown = requested;
                sharp = true;
                listener.onFrame(frame, true);
            } else {
                showPlaceholder(); // A filled slot may be next to the wanted time.
            }
        }
        pump();
    }

    @Override
    public void onFailed() {
        listener.onFailed();
    }

    private boolean isWanted(double time) {
        return Math.abs(time - wanted) < STEP_S;
    }

    private int slotOf(double time) {
        return Math.min(SLOTS - 1, Math.max(0, (int) (time / slotSeconds)));
    }

    /** One frame at a time, the wanted one first, so the rate adapts to how fast the stream answers. */
    private void pump() {
        if (decoding || Double.isNaN(wanted)) return;
        if (!sharp || !isWanted(shown)) {
            grab(wanted);
            return;
        }
        int slot = nextFill();
        if (slot >= 0) grab((slot + 0.5) * slotSeconds);
    }

    private void grab(double time) {
        decoding = true;
        requested = time;
        tried.set(slotOf(time));
        grabber.grab(time);
    }

    private int nextFill() {
        int center = slotOf(wanted);
        for (int distance = 1; distance <= FILL_NEIGHBORS; distance++) {
            if (center + distance < SLOTS && !tried.get(center + distance)) return center + distance;
            if (center - distance >= 0 && !tried.get(center - distance)) return center - distance;
        }
        int best = -1;
        for (int slot = 0; slot < SLOTS; slot += FILL_GRID) {
            if (!tried.get(slot) && (best < 0 || Math.abs(slot - center) < Math.abs(best - center))) best = slot;
        }
        return best;
    }

    /** Shows the nearest thumbnail unless the frame on screen is as close. */
    private void showPlaceholder() {
        if (Double.isNaN(wanted)) return;
        int center = slotOf(wanted);
        int best = -1;
        for (int slot = Math.max(0, center - PLACEHOLDER_REACH); slot <= Math.min(SLOTS - 1, center + PLACEHOLDER_REACH); slot++) {
            if (thumbnails[slot] != null && (best < 0 || Math.abs(times[slot] - wanted) < Math.abs(times[best] - wanted))) best = slot;
        }

        Bitmap frame = null;
        // Comparisons with NaN are false, so this also holds with nothing on screen.
        if (best >= 0 && !(Math.abs(shown - wanted) <= Math.abs(times[best] - wanted))) {
            frame = thumbnails[best];
            shown = times[best];
            sharp = false;
        }
        listener.onFrame(frame, Math.abs(shown - wanted) <= PLACEHOLDER_REACH * slotSeconds);
    }
}
