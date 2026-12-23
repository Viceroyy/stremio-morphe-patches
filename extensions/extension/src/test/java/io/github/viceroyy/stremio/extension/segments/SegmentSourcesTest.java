package io.github.viceroyy.stremio.extension.segments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SegmentSourcesTest {
    private static String describe(List<Segment> segments) {
        StringBuilder text = new StringBuilder();
        for (Segment segment : segments) {
            text.append(segment.category.key).append(' ').append(segment.start).append('-').append(segment.end).append(';');
        }
        return text.toString();
    }

    @Test
    public void introDbKeepsCompleteSegments() throws Exception {
        JSONObject response = new JSONObject("{\"intro\":{\"start_sec\":5,\"end_sec\":65.5},\"recap\":null,"
                + "\"outro\":{\"start_sec\":1300},\"post_credits\":{\"start_sec\":9,\"end_sec\":9}}");
        assertEquals("intro 5.0-65.5;", describe(IntroDb.parse(response)));
        assertTrue(IntroDb.parse(null).isEmpty());
    }

    @Test
    public void animeSkipTimestampsRunToTheNext() throws Exception {
        JSONArray timestamps = new JSONArray("[{\"at\":100,\"type\":{\"name\":\"Canon\"}},{\"at\":10,\"type\":{\"name\":\"Intro\"}},"
                + "{\"at\":1300,\"type\":{\"name\":\"New Credits\"}},{\"at\":5}]");
        assertEquals("intro 10.0-100.0;credits 1300.0-Infinity;", describe(AnimeSkip.parse(timestamps)));
    }

    @Test
    public void animeSkipMatchesEpisodesByNumberFirst() throws Exception {
        JSONArray episodes = new JSONArray("[{\"id\":\"a\",\"number\":\"17\",\"absoluteNumber\":\"5\"},{\"id\":\"b\",\"number\":\"5\"},"
                + "{\"id\":\"c\",\"number\":\"5.5\"},{\"id\":\"d\",\"number\":\"OVA 5\"},{\"id\":\"e\",\"number\":\"5\"}]");
        assertEquals(Arrays.asList("b", "e", "a"), AnimeSkip.matchEpisodes(episodes, 5));
    }

    @Test
    public void aniListEntryIsPickedBySeason() throws Exception {
        JSONArray entries = new JSONArray("[{\"anilist\":1,\"thetvdb-season\":1,\"themoviedb-season\":2},{\"anilist\":2,\"thetvdb-season\":2}]");
        assertEquals(2, AnimeSkip.aniListForSeason(entries, 2));
        assertEquals(0, AnimeSkip.aniListForSeason(entries, 3));
        assertEquals("the only entry covers every season", 7, AnimeSkip.aniListForSeason(new JSONArray("[{\"anilist\":7}]"), 3));
    }

    @Test
    public void introDbFillsOnlyMissingCategories() {
        List<Segment> merged = SegmentLoader.merge(
                Arrays.asList(new Segment(Category.INTRO, 50, 140, "A")),
                Arrays.asList(new Segment(Category.INTRO, 48, 141, "B"), new Segment(Category.RECAP, 0, 40, "B")));
        assertEquals("recap 0.0-40.0;intro 50.0-140.0;", describe(merged));
    }

    @Test
    public void segmentWithoutEndIsDroppedWhenBothSourcesHaveSegments() {
        List<Segment> open = Arrays.asList(new Segment(Category.INTRO, 820, Double.POSITIVE_INFINITY, "A"));
        assertEquals("the other source's intro is used", "intro 38.0-128.0;",
                describe(SegmentLoader.merge(open, Arrays.asList(new Segment(Category.INTRO, 38, 128, "B")))));
        assertEquals("even if it has no intro", "recap 0.0-30.0;",
                describe(SegmentLoader.merge(open, Arrays.asList(new Segment(Category.RECAP, 0, 30, "B")))));
    }

    @Test
    public void segmentWithoutEndLastsOneSecondWithOneSource() {
        assertEquals("intro 820.0-821.0;", describe(SegmentLoader.merge(
                Arrays.asList(new Segment(Category.INTRO, 820, Double.POSITIVE_INFINITY, "A")), Collections.emptyList())));
    }

    @Test
    public void creditsAndPreviewsCanRunToTheEnd() {
        List<Segment> last = Arrays.asList(new Segment(Category.PREVIEW, 1400, Double.POSITIVE_INFINITY, "A"));
        assertEquals("preview 1400.0-Infinity;", describe(SegmentLoader.merge(last, Collections.emptyList())));
        assertEquals("intro 5.0-65.0;preview 1400.0-Infinity;", describe(SegmentLoader.merge(
                last, Arrays.asList(new Segment(Category.INTRO, 5, 65, "B")))));
    }

    @Test
    public void episodeIdsAreRead() throws Exception {
        Episode series = Episode.of("series", "tt0386676", "tt0386676:2:3", null);
        assertEquals("tt0386676 2 3", series.imdbId + ' ' + series.season + ' ' + series.episode);
        assertEquals("tt0111161", Episode.of("movie", "tt0111161", "tt0111161", null).imdbId);
        assertNull("a series needs its episode", Episode.of("series", "tt0386676", "tt0386676", null).imdbId);

        Episode kitsu = Episode.of("series", "kitsu:12", "kitsu:12:7", "https://example.test/manifest.json");
        assertEquals("12 7", kitsu.kitsuId + ' ' + kitsu.kitsuEpisode);
        Episode mapped = kitsu.withImdbMapping(new JSONObject("{\"meta\":{\"imdb_id\":\"tt0388629\",\"videos\":["
                + "{\"id\":\"kitsu:12:7\",\"imdbSeason\":1,\"imdbEpisode\":7}]}}"));
        assertEquals("tt0388629 1 7", mapped.imdbId + ' ' + mapped.season + ' ' + mapped.episode);
    }
}
