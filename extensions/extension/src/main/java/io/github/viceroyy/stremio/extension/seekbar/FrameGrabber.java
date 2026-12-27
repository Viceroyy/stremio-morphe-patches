package io.github.viceroyy.stremio.extension.seekbar;

import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

import java.io.IOException;
import java.util.Collections;

/**
 * Decodes keyframes of a stream on its own thread, through its own connection. Create it and call
 * it on the main thread.
 */
final class FrameGrabber {
    /** 192 dp at a density of 2. */
    private static final int FRAME_WIDTH = 384;
    private static final int THUMBNAIL_WIDTH = 112;

    interface Callback {
        /** Called on the main thread once the stream is open. */
        void onReady();

        /** Called on the main thread. Both are null when there is no frame at that time. */
        void onFrame(Bitmap frame, Bitmap thumbnail);

        /** Called on the main thread when the stream cannot be decoded. */
        void onFailed();
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final HandlerThread thread = new HandlerThread("stremio-patches-previews", Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler worker;
    private final String source;
    private final Callback callback;
    private volatile boolean released;

    // Used on the worker only.
    private MediaMetadataRetriever retriever;
    /** Written on the worker, and closed from the main thread to end a running read. */
    private volatile HttpSource http;
    private int width;
    private int height;

    FrameGrabber(String source, Callback callback) {
        this.source = source;
        this.callback = callback;
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(() -> {
            if (released) return;
            try {
                open();
                answer(callback::onReady);
            } catch (RuntimeException e) { // What the platform throws for every kind of failure.
                answer(callback::onFailed);
            }
        });
    }

    /** Answers with the keyframe closest to a time in seconds. Only after {@link Callback#onReady}. */
    void grab(double time) {
        worker.post(() -> {
            if (released) return;
            try {
                Bitmap frame = decode(Math.round(time * 1_000_000));
                Bitmap thumbnail = frame == null ? null : Bitmap.createScaledBitmap(frame,
                        THUMBNAIL_WIDTH, Math.max(1, Math.round((float) THUMBNAIL_WIDTH * height / width)), true);
                answer(() -> callback.onFrame(frame, thumbnail));
            } catch (RuntimeException e) {
                answer(callback::onFailed);
            }
        });
    }

    void release() {
        released = true;
        HttpSource reading = http;
        if (reading != null) reading.close();
        worker.post(() -> {
            close();
            thread.quit();
        });
    }

    private void answer(Runnable callback) {
        MAIN.post(() -> {
            if (!released) callback.run();
        });
    }

    private void open() {
        boolean remote = source.startsWith("http");
        if (remote && openHttp()) return;

        retriever = new MediaMetadataRetriever();
        // The platform's own access also reads playlists, and servers without ranges.
        if (remote) retriever.setDataSource(source, Collections.emptyMap());
        else retriever.setDataSource(source);
        measure();
    }

    private void measure() {
        int videoWidth = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
        int videoHeight = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
        if (videoWidth <= 0 || videoHeight <= 0) throw new IllegalStateException("No video track");

        // Frames come out upright.
        boolean turned = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0;
        width = FRAME_WIDTH;
        height = Math.max(1, turned
                ? Math.round((float) FRAME_WIDTH * videoWidth / videoHeight)
                : Math.round((float) FRAME_WIDTH * videoHeight / videoWidth));
    }

    private boolean openHttp() {
        try {
            http = new HttpSource(source);
            if (released) throw new IllegalStateException("released");
            http.getSize(); // Fails here when the server has no ranges.
            retriever = new MediaMetadataRetriever();
            retriever.setDataSource(http);
            measure();
            return true;
        } catch (IOException | RuntimeException e) {
            close();
            if (released) throw new IllegalStateException(e);
            return false;
        }
    }

    private void close() {
        if (http != null) http.close();
        http = null;
        if (retriever == null) return;
        try {
            retriever.release();
        } catch (Exception ignored) {
            // Declared since API 29, and nothing is left to release.
        }
        retriever = null;
    }

    private int number(int key) {
        String value = retriever.extractMetadata(key);
        return value == null ? 0 : Integer.parseInt(value);
    }

    private Bitmap decode(long timeUs) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            return retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, width, height);
        }
        Bitmap full = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        return full == null ? null : Bitmap.createScaledBitmap(full, width, height, true);
    }
}
