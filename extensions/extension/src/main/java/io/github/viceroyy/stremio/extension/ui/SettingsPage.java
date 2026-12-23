package io.github.viceroyy.stremio.extension.ui;

import android.content.Context;

import io.github.viceroyy.stremio.extension.Features;
import io.github.viceroyy.stremio.extension.PlaybackSession;
import io.github.viceroyy.stremio.extension.Settings;
import io.github.viceroyy.stremio.extension.bridge.Compose;
import io.github.viceroyy.stremio.extension.bridge.ComposeFunction1;
import io.github.viceroyy.stremio.extension.bridge.ComposeFunction2;
import io.github.viceroyy.stremio.extension.bridge.ComposeFunction3;
import io.github.viceroyy.stremio.extension.segments.Category;

import java.util.Locale;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * The rows in the app's own settings, composed with the app's own components. Changes apply at once.
 * The patch makes the nested classes implement the app's function interfaces. Their instances never
 * change, so a change composes only its own row again.
 */
public final class SettingsPage {
    private static final String TITLE = "Patches";

    private static final Toggle[] SKIP = skipToggles();
    private static final Toggle INTRO_DB = new Toggle("Use IntroDB", s -> s.introDb, Settings::withIntroDb);
    private static final Toggle ANIME_SKIP = new Toggle("Use Anime-Skip", s -> s.animeSkip, Settings::withAnimeSkip);
    private static final ClientIdInput CLIENT_ID = new ClientIdInput();
    private static final Toggle PREVIEWS = new Toggle("Seek bar previews", s -> s.previews, Settings::withPreviews);
    private static final Toggle SYNC_SUBTITLES =
            new Toggle("Sync subtitles to speech", s -> s.syncSubtitles, Settings::withSyncSubtitles);

    private static final Object ROWS = Compose.composable(0x5A17C0D1, new Rows());
    private static final Object ITEM = Compose.composable(0x5A17C0D2, new Item());

    /** States of the {@link Settings} and of the client ID, which its row reads by itself. */
    private static Object settingsState;
    private static Object clientIdState;

    private SettingsPage() {
    }

    // ─── Called by the app ────────────────────────────────────────────────────

    /** Injection point. The name in the app's list of settings pages. */
    public static String title() {
        return TITLE;
    }

    /** Injection point. The composable for the list on a settings page. */
    public static Object item() {
        return ITEM;
    }

    // ─── State ────────────────────────────────────────────────────────────────

    private static Settings settings() {
        return (Settings) Compose.get(settingsState);
    }

    private static void change(Settings changed) {
        Context context = Overlay.activity();
        if (context == null) return;
        Settings previous = settings();
        changed.save(context);
        Compose.set(settingsState, changed);
        PlaybackSession.onSettingsChanged(previous, changed);
    }

    // ─── Composables ──────────────────────────────────────────────────────────

    public static final class Item implements ComposeFunction3 {
        @Override
        public Object patch_call(Object scope, Object composer, Object changed) {
            Context context = Overlay.activity();
            if (settingsState == null && context != null) {
                Settings settings = Settings.get(context);
                clientIdState = Compose.stateOf(settings.animeSkipClientId);
                settingsState = Compose.stateOf(settings);
            }
            if (settingsState != null) Compose.section(TITLE, ROWS, composer);
            return null;
        }
    }

    public static final class Rows implements ComposeFunction2 {
        @Override
        public Object patch_call(Object composer, Object changed) {
            Settings settings = settings();
            if (Features.skipSegments()) {
                for (Toggle toggle : SKIP) toggle.compose(settings, composer);
                Compose.divider(composer);
                INTRO_DB.compose(settings, composer);
                ANIME_SKIP.compose(settings, composer);
                Compose.textInput("Anime-Skip client ID", clientIdState, CLIENT_ID, composer);
            }
            if (Features.seekBarPreviews() || Features.syncSubtitles()) {
                if (Features.skipSegments()) Compose.divider(composer);
                if (Features.seekBarPreviews()) PREVIEWS.compose(settings, composer);
                if (Features.syncSubtitles()) SYNC_SUBTITLES.compose(settings, composer);
            }
            return null;
        }
    }

    // ─── Rows ─────────────────────────────────────────────────────────────────

    private static Toggle[] skipToggles() {
        Category[] categories = Category.values();
        Toggle[] toggles = new Toggle[categories.length];
        for (int i = 0; i < toggles.length; i++) {
            Category category = categories[i];
            toggles[i] = new Toggle("Skip " + category.label.toLowerCase(Locale.ROOT),
                    settings -> settings.skip.contains(category),
                    (settings, skipped) -> settings.withSkip(category, skipped));
        }
        return toggles;
    }

    /** A setting with a switch, and the switch's listener. */
    public static final class Toggle implements ComposeFunction1 {
        private final String label;
        private final Predicate<Settings> read;
        private final BiFunction<Settings, Boolean, Settings> write;

        Toggle(String label, Predicate<Settings> read, BiFunction<Settings, Boolean, Settings> write) {
            this.label = label;
            this.read = read;
            this.write = write;
        }

        void compose(Settings settings, Object composer) {
            Compose.toggle(label, read.test(settings), this, composer);
        }

        @Override
        public Object patch_call(Object checked) {
            change(write.apply(settings(), (Boolean) checked));
            return null;
        }
    }

    /** The listener of the client ID's dialog. */
    public static final class ClientIdInput implements ComposeFunction1 {
        @Override
        public Object patch_call(Object text) {
            Settings changed = settings().withAnimeSkipClientId((String) text);
            change(changed);
            Compose.set(clientIdState, changed.animeSkipClientId);
            return null;
        }
    }
}
