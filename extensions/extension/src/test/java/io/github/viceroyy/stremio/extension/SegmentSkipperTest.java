package io.github.viceroyy.stremio.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.viceroyy.stremio.extension.bridge.PlayerEngine;
import io.github.viceroyy.stremio.extension.segments.Category;
import io.github.viceroyy.stremio.extension.segments.Episode;
import io.github.viceroyy.stremio.extension.segments.Segment;

import org.junit.Test;

import java.util.Arrays;
import java.util.EnumSet;

public class SegmentSkipperTest {
    private static final int INTERVAL = 250;

    private static final class FakeEngine implements PlayerEngine {
        long position;
        float speed = 1;
        boolean playing = true;

        @Override
        public long patch_getPosition() {
            return position;
        }

        @Override
        public long patch_getDuration() {
            return 1_400_000;
        }

        @Override
        public boolean patch_isPlaying() {
            return playing;
        }

        @Override
        public float patch_getSpeed() {
            return speed;
        }

        @Override
        public void patch_seekTo(long time) {
            position = time;
        }
    }

    private final FakeEngine engine = new FakeEngine();
    private final Settings settings = new Settings(EnumSet.of(Category.INTRO, Category.CREDITS), true, true, "", true, true);

    private static NowPlaying video(Segment... segments) {
        NowPlaying video = new NowPlaying(Episode.of("series", "tt0000001", "tt0000001:1:1", null));
        video.segments = Arrays.asList(segments);
        return video;
    }

    private long check(NowPlaying video, long position, double duration) {
        engine.position = position;
        return SegmentSkipper.check(engine, video, settings, duration, INTERVAL);
    }

    @Test
    public void skipsOncePerVideo() {
        NowPlaying video = video(new Segment(Category.INTRO, 10, 90, "Test"));
        check(video, 10_100, 1400);
        assertEquals(90_000, engine.position);
        check(video, 20_000, 1400);
        assertEquals("seeking back is deliberate", 20_000, engine.position);
    }

    @Test
    public void leavesOtherCategoriesAndSlivers() {
        NowPlaying video = video(new Segment(Category.FILLER, 10, 90, "Test"), new Segment(Category.INTRO, 100, 190, "Test"));
        check(video, 20_000, 1400);
        assertEquals(20_000, engine.position);
        check(video, 189_600, 1400);
        assertEquals(189_600, engine.position);
    }

    @Test
    public void segmentWithoutEndWaitsForTheDuration() {
        NowPlaying video = video(new Segment(Category.CREDITS, 1300, Double.POSITIVE_INFINITY, "Test"));
        check(video, 1_310_000, 0);
        assertEquals(1_310_000, engine.position);
        check(video, 1_310_000, 1400);
        assertEquals(1_400_000, engine.position);
    }

    @Test
    public void doesNothingWhilePaused() {
        engine.playing = false;
        assertEquals(INTERVAL, check(video(new Segment(Category.INTRO, 10, 90, "Test")), 20_000, 1400));
        assertEquals(20_000, engine.position);
    }

    @Test
    public void wakesUpAtTheStartOfASegment() {
        NowPlaying video = video(new Segment(Category.INTRO, 10, 90, "Test"));
        assertEquals(INTERVAL, check(video, 5_000, 1400));
        long wait = check(video, 9_900, 1400);
        assertTrue("waits " + wait, wait >= 100 && wait <= 105);
        engine.speed = 2;
        wait = check(video, 9_900, 1400);
        assertTrue("waits " + wait, wait >= 50 && wait <= 55);
    }
}
