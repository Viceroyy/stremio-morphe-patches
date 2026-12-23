package io.github.viceroyy.stremio.extension;

import com.stremio.core.models.Player;
import com.stremio.core.types.addon.ResourceRequest;
import com.stremio.core.types.resource.MetaItem;
import com.stremio.core.types.resource.Video;

import io.github.viceroyy.stremio.extension.bridge.PlayerState;
import io.github.viceroyy.stremio.extension.segments.Episode;
import io.github.viceroyy.stremio.extension.segments.Segment;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * State of the playing video. It is replaced as a whole when the video changes, so a load that
 * finishes late cannot write into the next video. Used on the main thread only.
 */
final class NowPlaying {
    final Episode episode;
    /** Sorted by start. */
    List<Segment> segments = Collections.emptyList();
    /** Each segment is skipped once per video, because seeking back into it is deliberate. */
    final Set<Segment> skipped = Collections.newSetFromMap(new IdentityHashMap<>());
    String status = "Looking up segments…";

    NowPlaying(Episode episode) {
        this.episode = episode;
    }

    /** What the app plays, or null when it is not from an addon catalog. */
    static NowPlaying from(PlayerState state) {
        Player.Selected selected = state.patch_getSelected();
        if (selected == null) return null;

        ResourceRequest metaRequest = selected.getMetaRequest();
        ResourceRequest streamRequest = selected.getStreamRequest();
        MetaItem meta = state.patch_getMetaItem();
        Video video = state.patch_getCurrentVideo();

        String type = metaRequest != null ? metaRequest.getPath().getType() : meta != null ? meta.getType() : null;
        String id = metaRequest != null ? metaRequest.getPath().getId() : meta != null ? meta.getId() : null;
        if (type == null || id == null) return null;

        String videoId = streamRequest != null ? streamRequest.getPath().getId() : video != null ? video.getId() : id;
        return new NowPlaying(Episode.of(type, id, videoId, metaRequest == null ? null : metaRequest.getBase()));
    }
}
