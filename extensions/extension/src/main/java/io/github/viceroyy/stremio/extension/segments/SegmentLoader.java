package io.github.viceroyy.stremio.extension.segments;

import io.github.viceroyy.stremio.extension.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Loads and merges the segments of a video. */
public final class SegmentLoader {
    /** The merged segments, sorted by start, and what each source answered. */
    public static final class Result {
        public final List<Segment> segments;
        public final String status;

        Result(List<Segment> segments, String status) {
            this.segments = segments;
            this.status = status;
        }
    }

    public interface Callback {
        /** Called on any thread, and at once when the segments are already known. */
        void onLoaded(Result result);
    }

    /** Length of a segment whose end no source knows. */
    private static final double MISSING_END_S = 1;

    // One thread per source of a video, and per source of the video before it. They end when idle.
    private static final ExecutorService THREADS = createThreads();
    private static final Memo<Result> RESULTS = new Memo<>();

    private SegmentLoader() {
    }

    private static ExecutorService createThreads() {
        ThreadPoolExecutor threads = new ThreadPoolExecutor(4, 4, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                task -> new Thread(task, "stremio-patches-segments"));
        threads.allowCoreThreadTimeOut(true);
        return threads;
    }

    public static void load(Episode episode, Settings settings, Callback callback) {
        String key = episode.key + '|' + settings.sourcesSignature();
        Result known = RESULTS.peek(key);
        if (known != null) {
            callback.onLoaded(known);
            return;
        }

        // Both sources start at once.
        Future<List<Segment>> animeSkip = submit(settings.animeSkip,
                () -> AnimeSkip.load(episode, settings.animeSkipClientId));
        Future<List<Segment>> introDb = submit(settings.introDb, () -> IntroDb.load(episode));
        new Thread(() -> {
            Answer first = new Answer(AnimeSkip.NAME, animeSkip);
            Answer second = new Answer(IntroDb.NAME, introDb);
            Result result = new Result(merge(first.segments, second.segments), first.status + '\n' + second.status);
            if (!first.failed && !second.failed) RESULTS.put(key, result);
            callback.onLoaded(result);
        }, "stremio-patches-merge").start();
    }

    private static Future<List<Segment>> submit(boolean enabled, Callable<List<Segment>> source) {
        return enabled ? THREADS.submit(source) : null;
    }

    /** Anime-Skip is per episode and finer grained, so IntroDB fills only the categories it lacks. */
    static List<Segment> merge(List<Segment> animeSkip, List<Segment> introDb) {
        animeSkip = withoutMissingEnds(animeSkip, !introDb.isEmpty());
        EnumSet<Category> covered = EnumSet.noneOf(Category.class);
        for (Segment segment : animeSkip) covered.add(segment.category);

        List<Segment> merged = new ArrayList<>(animeSkip);
        for (Segment segment : introDb) if (!covered.contains(segment.category)) merged.add(segment);
        Collections.sort(merged, (a, b) -> Double.compare(a.start, b.start));
        return merged;
    }

    /**
     * The last timestamp of an episode has no end. For an intro, for example, that means the data is
     * incomplete, and skipping it would skip the rest of the episode. Such a segment is dropped when the
     * other source has segments, and otherwise lasts {@link #MISSING_END_S}.
     */
    private static List<Segment> withoutMissingEnds(List<Segment> segments, boolean otherSourceHasSegments) {
        List<Segment> complete = new ArrayList<>(segments.size());
        for (Segment segment : segments) {
            if (!Double.isInfinite(segment.end) || segment.category.canEndVideo()) {
                complete.add(segment);
            } else if (!otherSourceHasSegments) {
                complete.add(new Segment(segment.category, segment.start, segment.start + MISSING_END_S, segment.source));
            }
        }
        return complete;
    }

    /** What one source answered. */
    private static final class Answer {
        final List<Segment> segments;
        final String status;
        final boolean failed;

        Answer(String name, Future<List<Segment>> pending) {
            List<Segment> found = Collections.emptyList();
            String text;
            boolean error = false;
            if (pending == null) {
                text = "off";
            } else {
                try {
                    found = pending.get();
                    text = describe(found);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String message = cause == null ? null : cause.getMessage();
                    text = "error (" + (message == null ? String.valueOf(cause) : message) + ')';
                    error = true;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    text = "interrupted";
                    error = true;
                }
            }
            segments = found;
            status = name + ": " + text;
            failed = error;
        }

        private static String describe(List<Segment> segments) {
            if (segments.isEmpty()) return "nothing found";
            StringBuilder text = new StringBuilder();
            for (Segment segment : segments) {
                if (text.length() > 0) text.append(", ");
                text.append(segment.category.label);
            }
            return text.toString();
        }
    }
}
