package io.github.viceroyy.stremio.extension;

import android.content.Context;
import android.content.SharedPreferences;

import io.github.viceroyy.stremio.extension.segments.Category;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** An immutable snapshot of the settings. */
public final class Settings {
    private static final String FILE = "stremio_patches";
    private static volatile Settings current;

    /** Categories to skip. */
    public final Set<Category> skip;
    public final boolean introDb;
    public final boolean animeSkip;
    public final String animeSkipClientId;
    public final boolean previews;
    public final boolean syncSubtitles;

    Settings(Set<Category> skip, boolean introDb, boolean animeSkip, String animeSkipClientId,
             boolean previews, boolean syncSubtitles) {
        this.skip = Collections.unmodifiableSet(skip);
        this.introDb = introDb;
        this.animeSkip = animeSkip;
        this.animeSkipClientId = animeSkipClientId.trim();
        this.previews = previews;
        this.syncSubtitles = syncSubtitles;
    }

    public static Settings get(Context context) {
        Settings settings = current;
        if (settings == null) current = settings = load(context);
        return settings;
    }

    private static Settings load(Context context) {
        SharedPreferences stored = preferences(context);
        Set<Category> skip = EnumSet.noneOf(Category.class);
        for (Category category : Category.values()) {
            if (stored.getBoolean(skipKey(category), category.skippedByDefault)) skip.add(category);
        }
        return new Settings(skip,
                stored.getBoolean("introDb", true),
                stored.getBoolean("animeSkip", true),
                stored.getString("animeSkipClientId", ""),
                stored.getBoolean("previews", true),
                stored.getBoolean("syncSubtitles", true));
    }

    // ─── Copies with one change ───────────────────────────────────────────────

    public Settings withSkip(Category category, boolean skipped) {
        Set<Category> changed = EnumSet.noneOf(Category.class);
        changed.addAll(skip);
        if (skipped) changed.add(category);
        else changed.remove(category);
        return new Settings(changed, introDb, animeSkip, animeSkipClientId, previews, syncSubtitles);
    }

    public Settings withIntroDb(boolean enabled) {
        return new Settings(skip, enabled, animeSkip, animeSkipClientId, previews, syncSubtitles);
    }

    public Settings withAnimeSkip(boolean enabled) {
        return new Settings(skip, introDb, enabled, animeSkipClientId, previews, syncSubtitles);
    }

    public Settings withAnimeSkipClientId(String clientId) {
        return new Settings(skip, introDb, animeSkip, clientId, previews, syncSubtitles);
    }

    public Settings withPreviews(boolean enabled) {
        return new Settings(skip, introDb, animeSkip, animeSkipClientId, enabled, syncSubtitles);
    }

    public Settings withSyncSubtitles(boolean enabled) {
        return new Settings(skip, introDb, animeSkip, animeSkipClientId, previews, enabled);
    }

    // ─── Storage ──────────────────────────────────────────────────────────────

    public void save(Context context) {
        SharedPreferences.Editor editor = preferences(context).edit();
        for (Category category : Category.values()) editor.putBoolean(skipKey(category), skip.contains(category));
        editor.putBoolean("introDb", introDb)
                .putBoolean("animeSkip", animeSkip)
                .putString("animeSkipClientId", animeSkipClientId)
                .putBoolean("previews", previews)
                .putBoolean("syncSubtitles", syncSubtitles)
                .apply();
        current = this;
    }

    /** Changes when segments have to be loaded again. */
    public String sourcesSignature() {
        return introDb + "|" + animeSkip + '|' + animeSkipClientId;
    }

    private static String skipKey(Category category) {
        return "skip." + category.key;
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }
}
