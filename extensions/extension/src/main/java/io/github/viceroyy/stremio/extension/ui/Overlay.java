package io.github.viceroyy.stremio.extension.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/** Views above the app's own interface, and the activity they are in. Used on the main thread only. */
public final class Overlay {
    static final int BACKGROUND = 0xE616141C;
    public static final int ACCENT = 0xFF7B5BF5;
    static final int SECONDARY_TEXT = 0xFF999999;
    private static final int TOAST_MS = 5000;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable DISMISS_TOAST = Overlay::dismissToast;

    private static WeakReference<Activity> activity = new WeakReference<>(null);
    private static FrameLayout root;
    private static View toast;

    private static float touchX;
    private static float touchY;
    private static long touchTime = Long.MIN_VALUE;
    private static boolean touched;

    private Overlay() {
    }

    // ─── Called by the app ────────────────────────────────────────────────────

    /** Injection point. */
    public static void onCreate(Activity created) {
        dismissToast();
        activity = new WeakReference<>(created);
        root = null;
    }

    /** Injection point. Called with every touch before the app handles it. */
    public static void onTouch(MotionEvent event) {
        touchX = event.getX();
        touchY = event.getY();
        touchTime = event.getEventTime();
        int action = event.getActionMasked();
        touched = action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL;
    }

    // ─── State ────────────────────────────────────────────────────────────────

    /** The app's activity, or null once it is destroyed. */
    public static Activity activity() {
        Activity current = activity.get();
        return current == null || current.isDestroyed() ? null : current;
    }

    /** The last touch as {@code {x, y}} within {@link #root}, or null when it is older than {@code maxAgeMs}. */
    public static float[] recentTouch(long now, int maxAgeMs) {
        return touchTime != Long.MIN_VALUE && now - touchTime <= maxAgeMs ? new float[]{touchX, touchY} : null;
    }

    /** Whether a finger is on the screen. */
    public static boolean isTouched() {
        return touched;
    }

    /** The full window layer for overlay views, or null when there is no window to show them in. */
    public static ViewGroup root() {
        Activity current = activity();
        if (current == null || (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && current.isInPictureInPictureMode())) return null;
        if (root == null) {
            root = new FrameLayout(current);
            ((ViewGroup) current.getWindow().getDecorView()).addView(root, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        root.bringToFront();
        return root;
    }

    public static int dp(View view, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                view.getResources().getDisplayMetrics()));
    }

    public static GradientDrawable rounded(int color, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    // ─── Toast ────────────────────────────────────────────────────────────────

    /** Shows "● title detail [Undo]" for five seconds. */
    public static void showToast(String title, String detail, int color, Runnable onUndo) {
        dismissToast();
        ViewGroup parent = root();
        if (parent == null) return;

        SpannableStringBuilder text = new SpannableStringBuilder("●  ");
        text.setSpan(new ForegroundColorSpan(color), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int titleStart = text.length();
        text.append(title);
        text.setSpan(new StyleSpan(Typeface.BOLD), titleStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int detailStart = text.length();
        text.append("  ").append(detail);
        text.setSpan(new ForegroundColorSpan(SECONDARY_TEXT), detailStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new RelativeSizeSpan(0.86f), detailStart, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        LinearLayout pill = new LinearLayout(parent.getContext());
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(pill, 16), dp(pill, 6), dp(pill, 6), dp(pill, 6));
        pill.setBackground(rounded(BACKGROUND, dp(pill, 24)));
        pill.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);

        TextView label = new TextView(parent.getContext());
        label.setText(text);
        label.setTextColor(Color.WHITE);
        label.setTextSize(14);
        // The weight lets a long line wrap instead of pushing the button out.
        pill.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView undo = new TextView(parent.getContext());
        undo.setText("Undo");
        undo.setTextColor(Color.WHITE);
        undo.setTextSize(14);
        undo.setPadding(dp(pill, 14), dp(pill, 8), dp(pill, 14), dp(pill, 8));
        undo.setBackground(rounded(0x24FFFFFF, dp(pill, 18)));
        undo.setOnClickListener(view -> {
            dismissToast();
            onUndo.run();
        });
        LinearLayout.LayoutParams undoLayout = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        undoLayout.setMarginStart(dp(pill, 12));
        pill.addView(undo, undoLayout);

        FrameLayout.LayoutParams layout = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        layout.setMargins(dp(pill, 16), 0, dp(pill, 16), dp(pill, 112));
        parent.addView(pill, layout);
        pill.setAlpha(0);
        pill.animate().alpha(1).setDuration(200);
        toast = pill;
        MAIN.postDelayed(DISMISS_TOAST, TOAST_MS);
    }

    public static boolean isToastShown() {
        return toast != null;
    }

    public static void dismissToast() {
        MAIN.removeCallbacks(DISMISS_TOAST);
        if (toast == null) return;
        ViewGroup parent = (ViewGroup) toast.getParent();
        if (parent != null) parent.removeView(toast);
        toast = null;
    }
}
