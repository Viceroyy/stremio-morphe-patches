package io.github.viceroyy.stremio.extension;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import dev.jdtech.mpv.MPVLib;

import io.github.viceroyy.stremio.extension.bridge.MpvEngine;
import io.github.viceroyy.stremio.extension.bridge.PlaybackState;
import io.github.viceroyy.stremio.extension.bridge.PlayerController;
import io.github.viceroyy.stremio.extension.bridge.PlayerEngine;
import io.github.viceroyy.stremio.extension.bridge.PlayerState;
import io.github.viceroyy.stremio.extension.seekbar.PreviewCard;
import io.github.viceroyy.stremio.extension.segments.Segment;
import io.github.viceroyy.stremio.extension.segments.SegmentLoader;
import io.github.viceroyy.stremio.extension.subtitles.SubtitleSync;
import io.github.viceroyy.stremio.extension.ui.Overlay;

import java.util.Collections;
import java.util.List;

/**
 * Follows the app's player. The app's progress callback starts a timer that runs while a video
 * plays, because the callback alone is too coarse to skip on time in every engine.
 *
 * <p>Everything here runs on the main thread, except where noted.
 */
public final class PlaybackSession {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final String LOG_TAG = "StremioPatches";
    private static final int TICK_MS = 250;

    private static volatile PlayerController controller;
    private static volatile boolean ticking;
    /** Address the engine plays from. */
    private static volatile String source = "";

    private static PlayerState observedState;
    private static NowPlaying nowPlaying;
    /** In seconds, or 0 when unknown. */
    private static double duration;
    /** In seconds, at most one tick old. */
    private static volatile double position;
    private static String loggedStatus;

    private PlaybackSession() {
    }

    // ─── Called by the app ────────────────────────────────────────────────────

    /** Injection point. Called with every progress update, from any thread. */
    public static void onProgress(PlayerController updated) {
        if (ticking && controller == updated) return;
        controller = updated;
        ticking = true;
        MAIN.removeCallbacks(TICK);
        MAIN.post(TICK);
    }

    /** Injection point. Called right before an engine loads a stream. */
    public static void onLoad(Uri uri) {
        source = uri.toString();
        MAIN.post(() -> {
            // Also starts over when the same video plays again.
            observedState = null;
            nowPlaying = null;
            duration = 0;
            PreviewCard.release();
            SubtitleSync.reset();
        });
    }

    // ─── State ────────────────────────────────────────────────────────────────

    /** Can be called from any thread. */
    public static PlayerEngine engine() {
        PlayerController active = controller;
        return active == null ? null : (PlayerEngine) active.patch_getEngine();
    }

    public static PlaybackState playbackState() {
        return controller.patch_getPlaybackState();
    }

    public static PlayerController controller() {
        return controller;
    }

    /** Can be called from any thread. */
    public static String source() {
        return source;
    }

    /** In seconds, or 0 when unknown. The timer has not seen a video that was paused before it started to play. */
    public static double duration() {
        PlayerEngine engine = duration > 0 ? null : engine();
        return engine == null ? duration : duration(engine);
    }

    private static double duration(PlayerEngine engine) {
        return Math.max(0, engine.patch_getDuration() / 1000.0);
    }

    /** The segments of the playing video, sorted by start. */
    public static List<Segment> segments() {
        return nowPlaying == null ? Collections.emptyList() : nowPlaying.segments;
    }

    /**
     * Position in seconds, for other threads. Engines may only be asked on the main thread, so this is
     * the position of the last tick.
     */
    public static double lastPosition() {
        return position;
    }

    /** Position in seconds. */
    public static double position(PlayerEngine engine) {
        return engine.patch_getPosition() / 1000.0;
    }

    /**
     * Seeks to an exact time. The app runs mpv with {@code hr-seek=no}, where a plain seek lands
     * on the keyframe before, which can be seconds inside the segment that was skipped.
     */
    static void seek(PlayerEngine engine, double seconds) {
        if (engine instanceof MpvEngine) {
            MPVLib mpv = ((MpvEngine) engine).patch_getMpv();
            if (mpv != null) mpv.command(new String[]{"seek", String.valueOf(seconds), "absolute+exact"});
        } else {
            engine.patch_seekTo(Math.round(seconds * 1000));
        }
    }

    public static void onSettingsChanged(Settings previous, Settings settings) {
        if (!settings.previews) PreviewCard.release();
        if (!settings.syncSubtitles) SubtitleSync.reset();
        // Category toggles apply at once. Other sources need the segments again.
        if (nowPlaying != null && !previous.sourcesSignature().equals(settings.sourcesSignature())) {
            nowPlaying = NowPlaying.from(controller.patch_getPlayerState());
            loadSegments();
        }
    }

    // ─── Timer ────────────────────────────────────────────────────────────────

    private static final Runnable TICK = PlaybackSession::tick;

    private static void tick() {
        PlayerEngine engine = engine();
        if (engine == null) {
            ticking = false;
            clear();
            return;
        }
        Activity activity = Overlay.activity();
        if (activity == null) {
            ticking = false;
            return;
        }

        followVideo();
        position = position(engine);
        duration = duration(engine);
        Settings settings = Settings.get(activity);
        long next = TICK_MS;
        if (Features.skipSegments() && nowPlaying != null) {
            next = SegmentSkipper.check(engine, nowPlaying, settings, duration, TICK_MS);
        }
        if (Features.syncSubtitles()) SubtitleSync.tick(engine, settings);
        if (Log.isLoggable(LOG_TAG, Log.DEBUG)) logStatus();

        // The next progress callback starts the timer again after a pause. A visible toast keeps it
        // running, so that the toast goes away with the player.
        ticking = engine.patch_isPlaying() || Overlay.isToastShown();
        if (ticking) MAIN.postDelayed(TICK, next);
    }

    /** Logs what the features are doing, when it changes. Off unless {@code log.tag.StremioPatches} is DEBUG. */
    private static void logStatus() {
        StringBuilder text = new StringBuilder();
        if (nowPlaying == null) {
            text.append("No episode information");
        } else {
            text.append(nowPlaying.episode.key);
            if (Features.skipSegments()) text.append('\n').append(nowPlaying.status);
        }
        if (Features.seekBarPreviews()) text.append("\nPreviews: ").append(PreviewCard.status());
        if (Features.syncSubtitles()) text.append("\nSubtitle sync: ").append(SubtitleSync.status());

        String status = text.toString();
        if (status.equals(loggedStatus)) return;
        loggedStatus = status;
        Log.d(LOG_TAG, status);
    }

    private static void clear() {
        loggedStatus = null;
        observedState = null;
        nowPlaying = null;
        duration = 0;
        Overlay.dismissToast();
        PreviewCard.release();
        SubtitleSync.reset();
    }

    /** The app replaces its state object on every change, so most ticks end at the first comparison. */
    private static void followVideo() {
        PlayerState state = controller.patch_getPlayerState();
        if (state == observedState) return;
        observedState = state;

        NowPlaying updated = NowPlaying.from(state);
        String key = updated == null ? null : updated.episode.key;
        String previousKey = nowPlaying == null ? null : nowPlaying.episode.key;
        if (key == null ? previousKey == null : key.equals(previousKey)) return;

        nowPlaying = updated;
        Overlay.dismissToast(); // Its Undo belongs to the previous video.
        loadSegments();
    }

    private static void loadSegments() {
        NowPlaying loading = nowPlaying;
        Context context = Overlay.activity();
        if (loading == null || context == null || !Features.skipSegments()) return;
        SegmentLoader.load(loading.episode, Settings.get(context), result -> MAIN.post(() -> {
            loading.segments = result.segments;
            loading.status = result.status;
        }));
    }
}
