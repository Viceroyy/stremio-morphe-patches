package io.github.viceroyy.stremio.extension.seekbar;

import io.github.viceroyy.stremio.extension.bridge.ComposeFunction0;
import io.github.viceroyy.stremio.extension.bridge.ComposeFunction1;

/**
 * Wraps the seek bar's callbacks to show the preview card. A wrapper is reused for as long as the
 * app passes the same callback, because Compose restarts a gesture whose callback changed.
 */
public final class SeekListeners {
    /** The patch makes this class implement the app's function interface. */
    public static final class OnSeek implements ComposeFunction1 {
        private final ComposeFunction1 original;

        OnSeek(ComposeFunction1 original) {
            this.original = original;
        }

        @Override
        public Object patch_call(Object position) {
            Object result = original.patch_call(position);
            PreviewCard.show(((Number) position).doubleValue() / 1000);
            return result;
        }
    }

    /** The patch makes this class implement the app's function interface. */
    public static final class OnSeekFinished implements ComposeFunction0 {
        private final ComposeFunction0 original;

        OnSeekFinished(ComposeFunction0 original) {
            this.original = original;
        }

        @Override
        public Object patch_call() {
            Object result = original.patch_call();
            PreviewCard.hideSoon();
            return result;
        }
    }

    private static OnSeek onSeek;
    private static OnSeekFinished onSeekFinished;

    private SeekListeners() {
    }

    /** Injection point. */
    public static Object wrapOnSeek(ComposeFunction1 original) {
        if (onSeek == null || onSeek.original != original) onSeek = new OnSeek(original);
        return onSeek;
    }

    /** Injection point. */
    public static Object wrapOnSeekFinished(ComposeFunction0 original) {
        if (onSeekFinished == null || onSeekFinished.original != original) onSeekFinished = new OnSeekFinished(original);
        return onSeekFinished;
    }
}
