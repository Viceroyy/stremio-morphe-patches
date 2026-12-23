package io.github.viceroyy.stremio.extension.bridge;

import dev.jdtech.mpv.MPVLib;

/** The mpv {@link PlayerEngine}. */
public interface MpvEngine {
    /** The mpv instance, or null once released. */
    MPVLib patch_getMpv();
}
