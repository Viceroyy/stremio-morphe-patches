package io.github.viceroyy.stremio.extension;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import io.github.viceroyy.stremio.extension.segments.Category;

import org.junit.Test;

import java.util.EnumSet;

public class SettingsTest {
    private final Settings settings = new Settings(EnumSet.of(Category.INTRO), true, false, "id", false, true);

    @Test
    public void changesOneCategoryInACopy() {
        assertEquals(EnumSet.of(Category.INTRO, Category.RECAP), settings.withSkip(Category.RECAP, true).skip);
        assertEquals(EnumSet.noneOf(Category.class), settings.withSkip(Category.INTRO, false).skip);
        assertEquals(EnumSet.of(Category.INTRO), settings.skip);
    }

    @Test
    public void changesOnlyTheNamedSetting() {
        assertSettings(settings.withIntroDb(false), false, false, "id", false, true);
        assertSettings(settings.withAnimeSkip(true), true, true, "id", false, true);
        assertSettings(settings.withAnimeSkipClientId(" other "), true, false, "other", false, true);
        assertSettings(settings.withPreviews(true), true, false, "id", true, true);
        assertSettings(settings.withSyncSubtitles(false), true, false, "id", false, false);
    }

    @Test
    public void onlySourcesLoadSegmentsAgain() {
        assertEquals(settings.sourcesSignature(), settings.withSkip(Category.RECAP, true).sourcesSignature());
        assertNotEquals(settings.sourcesSignature(), settings.withAnimeSkip(true).sourcesSignature());
        assertNotEquals(settings.sourcesSignature(), settings.withAnimeSkipClientId("").sourcesSignature());
    }

    private static void assertSettings(Settings actual, boolean introDb, boolean animeSkip, String clientId,
                                       boolean previews, boolean syncSubtitles) {
        assertTrue(actual.skip.contains(Category.INTRO));
        assertFalse(actual.skip.contains(Category.RECAP));
        assertEquals(introDb, actual.introDb);
        assertEquals(animeSkip, actual.animeSkip);
        assertEquals(clientId, actual.animeSkipClientId);
        assertEquals(previews, actual.previews);
        assertEquals(syncSubtitles, actual.syncSubtitles);
    }
}
