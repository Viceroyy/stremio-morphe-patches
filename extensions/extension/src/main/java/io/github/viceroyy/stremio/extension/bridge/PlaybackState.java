package io.github.viceroyy.stremio.extension.bridge;

import java.util.List;

/** The app's playback state. */
public interface PlaybackState {
    /** The {@link PlayerTrack} of every subtitle. */
    List<?> patch_getTextTracks();

    /** The delay set in the subtitle menu, in milliseconds. */
    long patch_getSubtitleDelay();

    /** The offset the app itself adds to the menu's delay, in milliseconds. */
    long patch_getSubtitleSyncOffset();
}
