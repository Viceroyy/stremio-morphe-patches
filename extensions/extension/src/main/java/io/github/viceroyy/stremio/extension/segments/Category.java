package io.github.viceroyy.stremio.extension.segments;

/** Kinds of segment, with their default setting and their color on the seek bar. */
public enum Category {
    INTRO("intro", "Intro", true, 0xFF00E5FF),
    MIXED_INTRO("mixedIntro", "Mixed intro", false, 0xFF7FDFFF),
    RECAP("recap", "Recap", true, 0xFFFF9F1A),
    CREDITS("credits", "Credits", true, 0xFF3D5AFE),
    MIXED_CREDITS("mixedCredits", "Mixed credits", false, 0xFF8C9EFF),
    PREVIEW("preview", "Preview", true, 0xFF00B0A0),
    BRANDING("branding", "Branding", true, 0xFFFFD600),
    TITLE_CARD("titleCard", "Title card", false, 0xFFE040FB),
    TRANSITION("transition", "Transition", false, 0xFF9E9E9E),
    FILLER("filler", "Filler", false, 0xFF7C4DFF),
    POST_CREDITS("postCredits", "Post-credits scene", false, 0xFFFF4081);

    /** Name in the stored settings. */
    public final String key;
    public final String label;
    public final boolean skippedByDefault;
    public final int color;

    Category(String key, String label, boolean skippedByDefault, int color) {
        this.key = key;
        this.label = label;
        this.skippedByDefault = skippedByDefault;
        this.color = color;
    }

    /** Whether a segment of this kind can be the last of a video, so that it needs no end. */
    boolean canEndVideo() {
        return this == CREDITS || this == MIXED_CREDITS || this == PREVIEW || this == POST_CREDITS;
    }
}
