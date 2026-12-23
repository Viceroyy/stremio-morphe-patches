package io.github.viceroyy.stremio.extension.bridge;

import com.stremio.core.models.Player;
import com.stremio.core.types.resource.MetaItem;
import com.stremio.core.types.resource.Video;

/** What the app is playing. Every value can be null while it loads. */
public interface PlayerState {
    Player.Selected patch_getSelected();

    MetaItem patch_getMetaItem();

    Video patch_getCurrentVideo();
}
