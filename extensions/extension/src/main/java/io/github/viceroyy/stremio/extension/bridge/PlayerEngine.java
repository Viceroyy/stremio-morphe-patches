package io.github.viceroyy.stremio.extension.bridge;

/** What the app's ExoPlayer, VLC and mpv engines have in common. Times are in milliseconds. */
public interface PlayerEngine {
    long patch_getPosition();

    long patch_getDuration();

    boolean patch_isPlaying();

    float patch_getSpeed();

    void patch_seekTo(long position);
}
