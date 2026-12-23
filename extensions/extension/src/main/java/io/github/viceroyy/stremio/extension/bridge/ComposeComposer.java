package io.github.viceroyy.stremio.extension.bridge;

/** The Compose {@code Composer}, with the one composable the seek bar marks need. */
public interface ComposeComposer {
    /** Starts a group that is replaced as a whole when its key changes. */
    void patch_startReplaceGroup(int key);

    void patch_endReplaceGroup();

    /** Composes a segment on the seek bar's track. Both values are in pixels. */
    void patch_seekBarSegment(float start, float width);
}
