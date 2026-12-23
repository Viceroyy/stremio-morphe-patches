package io.github.viceroyy.stremio.extension.subtitles;

import android.app.Activity;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import com.stremio.core.types.subtitle.Subtitle;

import dev.jdtech.mpv.MPVLib;

import io.github.viceroyy.stremio.extension.PlaybackSession;
import io.github.viceroyy.stremio.extension.Settings;
import io.github.viceroyy.stremio.extension.bridge.MpvEngine;
import io.github.viceroyy.stremio.extension.bridge.PlaybackState;
import io.github.viceroyy.stremio.extension.bridge.PlayerController;
import io.github.viceroyy.stremio.extension.bridge.PlayerEngine;
import io.github.viceroyy.stremio.extension.bridge.PlayerTrack;
import io.github.viceroyy.stremio.extension.segments.Http;
import io.github.viceroyy.stremio.extension.ui.Overlay;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Syncs addon subtitles to the speech. Subtitles inside the video are in sync already.
 *
 * <p>While an addon subtitle is on, the sound of the next few minutes is decoded once and matched
 * with the subtitle's lines. The delay is set through the app's own subtitle menu, so it shows there
 * and is kept like one set by hand. A match is checked again every {@link #RECHECK_S}, because a cut
 * or an ad break can shift the rest of a video.
 *
 * <p>Runs on the main thread, except where noted.
 */
public final class SubtitleSync {
    private static final int PIECE_S = 4;
    /** About two minutes: enough to notice a shift, short enough to leave it undiluted. */
    private static final int RECENT_PIECES = 30;
    /** About four minutes: the most sound a match uses. */
    private static final int MAX_PIECES = 60;
    /** New pieces between two attempts. */
    private static final int EVALUATE_EVERY = 3;
    private static final int MIN_STRETCH_S = 12;

    /** The more sound was heard, the smaller a lead over every other delay is proof. */
    private static final double[] PROOF_SECONDS = {170, 118, 88};
    private static final double[] PROOF_MARGINS = {1.25, 1.35, 1.6};
    private static final double MIN_STRENGTH = 3;
    /** Subtitles made for another frame rate drift by seconds a minute. */
    private static final double[] RATES = {1, 25 / 23.976, 23.976 / 25, 25.0 / 24, 24.0 / 25};
    private static final double RATE_MARGIN = 1.45;

    /** Two attempts in a row must agree this closely. */
    private static final double AGREE_S = 0.3;
    /** A smaller error is not worth a change. */
    private static final double TOLERANCE_S = 0.15;
    /** Once matched, only a larger error is a shift and not measuring noise. */
    private static final double RESYNC_S = 0.3;

    /** Every check downloads its sound. */
    private static final int RECHECK_S = 600;
    private static final int RETRY_MS = 60_000;
    /** Bounds the downloads where nothing matches. A match is good for longer than this. */
    private static final int AGAIN_MS = 300_000;
    private static final int TICK_MS = 2000;
    private static final int SUBTITLE_TIMEOUT_MS = 20_000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = createWorker();

    /** The selected subtitle. Replaced as a whole when the selection or the stream changes. */
    private static final class Target {
        final String id;
        final String url;
        final String source;

        // Written by the worker.
        volatile List<Cue> cues;
        volatile Found candidate;
        volatile Found found;
        volatile double checkAt;
        volatile String problem = "";
        volatile int secondsHeard;

        // Written by either thread, and never cleared.
        volatile String stopped = "";

        /** The delay in the menu after the last change made here. */
        long delayMs;

        Target(String id, String url, String source) {
            this.id = id;
            this.url = url;
            this.source = source;
        }

        boolean is(String otherId, String otherSource) {
            return (id == null ? otherId == null : id.equals(otherId)) && source.equals(otherSource);
        }
    }

    /** The delay at one position. With the rate, it gives the delay at any other. */
    private static final class Found {
        final double pivot;
        final double delay;
        final double rate;

        Found(double pivot, double delay, double rate) {
            this.pivot = pivot;
            this.delay = delay;
            this.rate = rate;
        }

        double delayAt(double time) {
            return delay + (time - pivot) * (1 - 1 / rate);
        }
    }

    private static volatile Target target = new Target(null, null, "");
    private static long lastTick;
    /** Time before which no sound is downloaded. */
    private static volatile long downloadAt;
    private static volatile boolean busy;

    private SubtitleSync() {
    }

    private static ExecutorService createWorker() {
        ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                task -> new Thread(() -> {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                    task.run();
                }, "stremio-patches-subtitles"));
        worker.allowCoreThreadTimeOut(true);
        return worker;
    }

    // ─── Driver ───────────────────────────────────────────────────────────────

    /** Called several times a second. Between ticks it is one comparison. */
    public static void tick(PlayerEngine engine, Settings settings) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastTick < TICK_MS || !settings.syncSubtitles) return;
        lastTick = now;

        PlaybackState state = PlaybackSession.playbackState();
        Subtitle subtitle = selectedSubtitle(engine, state);
        String id = subtitle == null ? null : subtitle.getId();
        String source = PlaybackSession.source();
        Target current = target;
        if (!current.is(id, source)) {
            downloadAt = 0;
            target = current = new Target(id, subtitle == null ? null : subtitle.getUrl(), source);
        }
        if (current.id == null || !current.stopped.isEmpty()) return;

        Found found = current.found;
        if (found != null) {
            // A delay set by hand after the match is what the viewer wants.
            if (state.patch_getSubtitleDelay() != current.delayMs) {
                current.stopped = "paused, the delay was changed by hand";
                return;
            }
            if (found.rate != 1) apply(current, found, "", TOLERANCE_S);
        }

        if (busy || now < downloadAt || PlaybackSession.duration() <= 0) return;
        double position = PlaybackSession.position(engine);
        if (found != null && position < current.checkAt && position >= found.pivot - RECHECK_S) return;

        Activity activity = Overlay.activity();
        if (activity == null) return;
        Context context = activity.getApplicationContext();
        Target working = current;
        busy = true;
        WORKER.execute(() -> work(context, working));
    }

    private static Subtitle selectedSubtitle(PlayerEngine engine, PlaybackState state) {
        List<?> tracks = state.patch_getTextTracks();
        for (Object track : tracks) {
            if (((PlayerTrack) track).patch_isSelected()) return PlaybackSession.controller().patch_findSubtitle(track);
        }

        // With mpv, the app does not mark a subtitle that it selected before the addons had answered.
        MPVLib mpv = engine instanceof MpvEngine ? ((MpvEngine) engine).patch_getMpv() : null;
        String shown = mpv == null ? null : mpv.getPropertyString("current-tracks/sub/external-filename");
        if (shown == null) return null;
        for (Object track : tracks) {
            Uri uri = ((PlayerTrack) track).patch_getUri();
            if (uri != null && shown.equals(uri.toString())) return PlaybackSession.controller().patch_findSubtitle(track);
        }
        return null;
    }

    /** Forgets the stream and stops the work on it. */
    public static void reset() {
        target = new Target(null, null, "");
        downloadAt = 0;
    }

    public static String status() {
        if (!Settings.get(Overlay.activity()).syncSubtitles) return "off";
        Target current = target;
        if (current.id == null) return "waiting for an addon subtitle (built-in ones are already in sync)";
        if (!current.stopped.isEmpty()) return current.stopped;
        Found found = current.found;
        if (found != null) {
            return String.format(Locale.ROOT, "in sync at %.1f s%s", current.delayMs / 1000.0,
                    found.rate == 1 ? "" : ", following a different frame rate");
        }
        if (!current.problem.isEmpty()) return "trying again (" + current.problem + ')';
        return "listening (" + current.secondsHeard + " s heard)";
    }

    /**
     * Sets the delay for the current position.
     *
     * @param announcement Shown when the delay changes, unless empty.
     */
    private static void apply(Target applied, Found found, String announcement, double tolerance) {
        PlayerEngine engine = PlaybackSession.engine();
        if (target != applied || engine == null) return;

        PlayerController controller = PlaybackSession.controller();
        PlaybackState state = PlaybackSession.playbackState();
        long before = state.patch_getSubtitleDelay();
        // The app adds its own offset to the delay in the menu.
        long wanted = Math.round(found.delayAt(PlaybackSession.position(engine)) * 1000) - state.patch_getSubtitleSyncOffset();
        if (Math.abs(wanted - before) <= tolerance * 1000) {
            applied.delayMs = before;
            return;
        }

        controller.patch_setSubtitleDelay(wanted);
        applied.delayMs = wanted;
        lastTick = SystemClock.elapsedRealtime(); // The app reports the new delay a moment later.
        if (announcement.isEmpty()) return;
        Overlay.showToast(announcement,
                String.format(Locale.ROOT, "%s%.1f s", wanted > 0 ? "+" : "−", Math.abs(wanted) / 1000.0),
                Overlay.ACCENT,
                () -> {
                    applied.stopped = "off for this subtitle";
                    if (target == applied) controller.patch_setSubtitleDelay(before);
                });
    }

    // ─── Worker ───────────────────────────────────────────────────────────────

    private static void work(Context context, Target working) {
        try {
            downloadAt = SystemClock.elapsedRealtime() + RETRY_MS; // After a failure.
            if (working.cues == null) loadCues(working);
            if (working.stopped.isEmpty()) {
                listen(context, working);
                downloadAt = SystemClock.elapsedRealtime() + AGAIN_MS;
            }
            working.problem = "";
        } catch (Exception e) {
            working.problem = e.getMessage() == null ? e.toString() : e.getMessage();
        } finally {
            if (target != working) downloadAt = 0; // The delay was for another subtitle.
            busy = false;
        }
    }

    private static void loadCues(Target working) throws Exception {
        List<Cue> cues = CueParser.parse(Http.getBytes(working.url, SUBTITLE_TIMEOUT_MS));
        if (cues.isEmpty()) working.stopped = "this subtitle file could not be read";
        else working.cues = cues;
    }

    /** Whether the work is still for what is playing. */
    private static boolean isWanted(Target working) {
        return target == working && working.stopped.isEmpty() && PlaybackSession.engine() != null;
    }

    /** Matches the sound ahead until two attempts agree, or the window ends. */
    private static void listen(Context context, Target working) throws Exception {
        double start = Math.max(0, PlaybackSession.lastPosition() - PIECE_S);
        SpeechMatcher matcher = new SpeechMatcher();
        List<SpeechMatcher.Piece> pieces = new ArrayList<>(MAX_PIECES);
        working.candidate = null;
        try (AudioSampler sampler = new AudioSampler(context, working.source, start, MAX_PIECES * PIECE_S,
                () -> isWanted(working))) {
            while (pieces.size() < MAX_PIECES) {
                float[] samples = sampler.read(PIECE_S * SpeechMatcher.RATE);
                if (samples == null) break;
                pieces.add(matcher.analyze(start + pieces.size() * PIECE_S, samples));
                working.secondsHeard = pieces.size() * PIECE_S;
                if (pieces.size() % EVALUATE_EVERY == 0 && evaluate(working, pieces)) return;
            }
        }
        // Silence, music or too little sound: a match already made stands.
        if (working.found != null) working.checkAt = PlaybackSession.lastPosition() + RECHECK_S;
    }

    /** One attempt. Returns whether it settled the delay. */
    private static boolean evaluate(Target working, List<SpeechMatcher.Piece> pieces) {
        double pivot = PlaybackSession.lastPosition();
        SpeechMatcher.Match match = null;
        if (working.found != null) {
            match = match(pieces.subList(Math.max(0, pieces.size() - RECENT_PIECES), pieces.size()), working, pivot);
        }
        if (match == null) match = match(pieces, working, pivot);

        Found previous = working.candidate;
        if (match == null) {
            if (working.found == null) working.candidate = null;
            return false;
        }
        Found found = new Found(pivot, match.delay, match.rate);
        working.candidate = found;
        if (previous == null || previous.rate != found.rate || Math.abs(previous.delayAt(pivot) - found.delay) > AGREE_S) {
            return false; // The next pieces confirm it.
        }

        boolean first = working.found == null;
        String announcement = first ? "Subtitles synced" : found.rate == 1 ? "Subtitles synced again" : "";
        double tolerance = first || found.rate != 1 ? TOLERANCE_S : RESYNC_S;
        working.checkAt = pivot + RECHECK_S;
        // The menu's delay and the match change together on the main thread, where the two are compared.
        MAIN.post(() -> {
            if (target != working) return;
            apply(working, found, announcement, tolerance);
            working.found = found;
        });
        return true;
    }

    /** The proven match of these pieces around the current position, or null. */
    private static SpeechMatcher.Match match(List<SpeechMatcher.Piece> pieces, Target working, double pivot) {
        List<SpeechMatcher.Stretch> stretches = new ArrayList<>();
        int frames = 0;
        for (SpeechMatcher.Stretch stretch : SpeechMatcher.stretches(pieces)) {
            if (stretch.frames * SpeechMatcher.FRAME_S < MIN_STRETCH_S) continue;
            stretches.add(stretch);
            frames += stretch.frames;
        }
        double seconds = frames * SpeechMatcher.FRAME_S;
        if (seconds < PROOF_SECONDS[PROOF_SECONDS.length - 1]) return null;

        Found found = working.found;
        double knownRate = found == null ? 1 : found.rate;
        SpeechMatcher.Match known = SpeechMatcher.match(stretches, working.cues, pivot, knownRate);
        if (isProven(known, seconds)) return known;
        if (seconds < PROOF_SECONDS[0]) return null;

        SpeechMatcher.Match best = null;
        for (double rate : RATES) {
            if (rate == knownRate) continue;
            SpeechMatcher.Match other = SpeechMatcher.match(stretches, working.cues, pivot, rate);
            boolean enough = rate == 1 ? isProven(other, seconds)
                    : other.strength >= MIN_STRENGTH && other.margin >= RATE_MARGIN;
            if (enough && (best == null || other.strength > best.strength)) best = other;
        }
        return best;
    }

    private static boolean isProven(SpeechMatcher.Match match, double seconds) {
        if (match.strength < MIN_STRENGTH) return false;
        for (int i = 0; i < PROOF_SECONDS.length; i++) {
            if (seconds >= PROOF_SECONDS[i] && match.margin >= PROOF_MARGINS[i]) return true;
        }
        return false;
    }
}
