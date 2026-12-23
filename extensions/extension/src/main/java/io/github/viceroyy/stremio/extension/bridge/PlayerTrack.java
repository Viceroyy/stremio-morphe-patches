package io.github.viceroyy.stremio.extension.bridge;

import android.net.Uri;

/** An audio or subtitle track. */
public interface PlayerTrack {
    boolean patch_isSelected();

    /** Address of an addon subtitle, or null. */
    Uri patch_getUri();
}
