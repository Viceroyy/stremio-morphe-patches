package io.github.viceroyy.stremio.extension.seekbar;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.viceroyy.stremio.extension.Features;
import io.github.viceroyy.stremio.extension.PlaybackSession;
import io.github.viceroyy.stremio.extension.Settings;
import io.github.viceroyy.stremio.extension.segments.Segment;
import io.github.viceroyy.stremio.extension.ui.Overlay;

import java.util.List;
import java.util.Locale;

/**
 * The card above the seek bar while scrubbing: a frame of the video, the segment and the time.
 * Used on the main thread only.
 */
public final class PreviewCard {
    private static final int IMAGE_WIDTH_DP = 192;
    /** Room for a fingertip between the touch and the card. */
    private static final int TOUCH_GAP_DP = 40;
    /** Height of the controls below the seek bar, for a remote or a keyboard. */
    private static final int CONTROLS_HEIGHT_DP = 128;
    private static final int TOUCH_MAX_AGE_MS = 1500;
    /** Long enough to see where a tap on the bar went. */
    private static final int HIDE_DELAY_MS = 500;
    /** Hides the card when a gesture ends without telling the seek bar. */
    private static final int ABANDONED_MS = 4000;
    private static final int RETRY_MS = 15_000;
    /** A hidden card keeps its decoder, its connection and its frames this long. */
    private static final int IDLE_MS = 30_000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable HIDE = PreviewCard::hide;
    private static final Runnable ABANDON = PreviewCard::hideWhenAbandoned;
    private static final Runnable RETIRE = PreviewCard::release;

    private static PreviewCard card;
    private static Storyboard storyboard;
    private static String storyboardSource = "";
    /** A source that failed is not tried again before {@link #retryAt}. */
    private static String failedSource = "";
    private static long retryAt;

    private final ViewGroup parent;
    private final LinearLayout view;
    private final ImageView image;
    private final TextView segmentLabel;
    private final TextView timeLabel;

    // ─── Control ──────────────────────────────────────────────────────────────

    /** @param time In seconds. */
    static void show(double time) {
        double duration = PlaybackSession.duration();
        ViewGroup parent = Overlay.root();
        if (parent == null || duration <= 0) return;

        if (card == null || card.parent != parent) {
            remove();
            card = new PreviewCard(parent);
        }
        MAIN.removeCallbacks(RETIRE);
        MAIN.removeCallbacks(HIDE);
        MAIN.removeCallbacks(ABANDON);
        MAIN.postDelayed(ABANDON, ABANDONED_MS);

        card.showTime(time, duration);
        prepareStoryboard(duration);
        if (storyboard != null) storyboard.want(time);
        card.view.setVisibility(View.VISIBLE);
        card.place(time / duration);
    }

    static void hideSoon() {
        if (card == null) return;
        MAIN.removeCallbacks(HIDE);
        MAIN.postDelayed(HIDE, HIDE_DELAY_MS);
    }

    /** A finger that rests on the bar still wants the frame, which can take a while from a slow server. */
    private static void hideWhenAbandoned() {
        if (Overlay.isTouched()) MAIN.postDelayed(ABANDON, HIDE_DELAY_MS);
        else hide();
    }

    private static void hide() {
        MAIN.removeCallbacks(ABANDON);
        if (card == null) return;
        card.view.setVisibility(View.GONE);
        if (storyboard != null) storyboard.pause();
        MAIN.postDelayed(RETIRE, IDLE_MS);
    }

    /** Frees everything the card holds. */
    public static void release() {
        MAIN.removeCallbacks(HIDE);
        MAIN.removeCallbacks(ABANDON);
        MAIN.removeCallbacks(RETIRE);
        releaseStoryboard();
        remove();
    }

    public static String status() {
        if (!Settings.get(Overlay.activity()).previews) return "off";
        String source = PlaybackSession.source();
        if (source.isEmpty()) return "waiting for playback";
        return hasFailed(source) ? "unavailable (the stream could not be read or decoded)" : "from the stream";
    }

    private static void remove() {
        if (card != null) card.parent.removeView(card.view);
        card = null;
    }

    private static void releaseStoryboard() {
        if (storyboard != null) storyboard.release();
        storyboard = null;
        storyboardSource = "";
    }

    /** The reason can be the connection, so a failure does not last. */
    private static boolean hasFailed(String source) {
        return source.equals(failedSource) && SystemClock.elapsedRealtime() < retryAt;
    }

    private static void prepareStoryboard(double duration) {
        String source = PlaybackSession.source();
        if (source.equals(storyboardSource)) return;
        releaseStoryboard();
        if (source.isEmpty() || hasFailed(source) || !Settings.get(Overlay.activity()).previews) return;

        storyboardSource = source;
        storyboard = new Storyboard(source, duration, new Storyboard.Listener() {
            @Override
            public void onFrame(Bitmap frame, boolean near) {
                if (card != null) card.showFrame(frame, near);
            }

            @Override
            public void onFailed() {
                failedSource = source;
                retryAt = SystemClock.elapsedRealtime() + RETRY_MS;
                releaseStoryboard();
                if (card != null) card.image.setVisibility(View.GONE);
            }
        });
    }

    // ─── View ─────────────────────────────────────────────────────────────────

    private PreviewCard(ViewGroup parent) {
        this.parent = parent;
        view = new LinearLayout(parent.getContext());
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        int padding = Overlay.dp(view, 5);
        view.setPadding(padding, padding, padding, padding);
        view.setBackground(Overlay.rounded(0xFF0F0D20, Overlay.dp(view, 10)));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        // The size changes with the first frame, and the place depends on the size.
        view.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) move();
        });

        image = new ImageView(parent.getContext());
        image.setAdjustViewBounds(true);
        image.setVisibility(View.GONE);
        int radius = Overlay.dp(view, 7);
        image.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        image.setClipToOutline(true);
        view.addView(image, new LinearLayout.LayoutParams(
                Overlay.dp(view, IMAGE_WIDTH_DP), ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout labels = new LinearLayout(parent.getContext());
        labels.setPadding(padding, Overlay.dp(view, 3), padding, 0);
        segmentLabel = label();
        segmentLabel.setCompoundDrawablePadding(padding);
        timeLabel = label();
        timeLabel.setFontFeatureSettings("tnum");
        labels.addView(segmentLabel);
        labels.addView(timeLabel);
        view.addView(labels, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        parent.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.LEFT));
    }

    private TextView label() {
        TextView label = new TextView(parent.getContext());
        label.setTextColor(Color.WHITE);
        label.setTextSize(14);
        return label;
    }

    private void showTime(double time, double duration) {
        long total = Math.max(0, (long) time);
        timeLabel.setText(String.format(Locale.ROOT, "%02d:%02d:%02d", total / 3600, total / 60 % 60, total % 60));

        Segment segment = Features.skipSegments() ? segmentAt(time, duration) : null;
        segmentLabel.setVisibility(segment == null ? View.GONE : View.VISIBLE);
        if (segment != null) {
            segmentLabel.setText(segment.category.label + "  ·  ");
            GradientDrawable swatch = Overlay.rounded(segment.category.color, Overlay.dp(view, 5));
            int size = Overlay.dp(view, 9);
            swatch.setBounds(0, 0, size, size);
            segmentLabel.setCompoundDrawables(swatch, null, null, null);
        }
    }

    /** The innermost segment at a time: they are sorted by start, so the last match. */
    private static Segment segmentAt(double time, double duration) {
        if (time >= duration) return null;
        List<Segment> segments = PlaybackSession.segments();
        for (int i = segments.size() - 1; i >= 0; i--) {
            Segment segment = segments.get(i);
            if (segment.start <= time && time < segment.end) return segment;
        }
        return null;
    }

    /** @param frame Null keeps the frame on screen. */
    private void showFrame(Bitmap frame, boolean near) {
        if (frame != null) {
            image.setImageBitmap(frame);
            image.setVisibility(View.VISIBLE);
        }
        image.setAlpha(near ? 1f : 0.55f);
    }

    private float anchorX;
    private float anchorBottom;

    /** Puts the card above the finger, or above the position on the seek bar without one. */
    private void place(double fraction) {
        float[] touch = Overlay.recentTouch(SystemClock.uptimeMillis(), TOUCH_MAX_AGE_MS);
        if (touch != null) {
            anchorX = touch[0];
            anchorBottom = touch[1] - Overlay.dp(view, TOUCH_GAP_DP);
        } else {
            anchorX = (float) (parent.getWidth() * fraction);
            anchorBottom = parent.getHeight() - Overlay.dp(view, CONTROLS_HEIGHT_DP);
        }
        move();
    }

    private void move() {
        int margin = Overlay.dp(view, 8);
        float right = parent.getWidth() - view.getWidth() - margin;
        view.setTranslationX(Math.max(margin, Math.min(right, anchorX - view.getWidth() / 2f)));
        view.setTranslationY(Math.max(margin, anchorBottom - view.getHeight()));
    }
}
