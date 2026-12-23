package io.github.viceroyy.stremio.extension;

/** Which patches are applied. Each patch makes its own method return true. */
public final class Features {
    private Features() {
    }

    public static boolean skipSegments() {
        return false;
    }

    public static boolean seekBarPreviews() {
        return false;
    }

    public static boolean syncSubtitles() {
        return false;
    }
}
