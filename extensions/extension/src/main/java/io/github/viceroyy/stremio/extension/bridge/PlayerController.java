package io.github.viceroyy.stremio.extension.bridge;

import com.stremio.core.types.subtitle.Subtitle;

/** The app's player controller, which owns the engine and the playback state. */
public interface PlayerController {
    /** The active {@link PlayerEngine}, or null when nothing is loaded. */
    Object patch_getEngine();

    PlaybackState patch_getPlaybackState();

    PlayerState patch_getPlayerState();

    /** Sets the delay the subtitle menu shows, in milliseconds. Positive shows subtitles later. */
    void patch_setSubtitleDelay(long milliseconds);

    /** The addon subtitle behind a {@link PlayerTrack}, or null for a track inside the video. */
    Subtitle patch_findSubtitle(Object track);
}
