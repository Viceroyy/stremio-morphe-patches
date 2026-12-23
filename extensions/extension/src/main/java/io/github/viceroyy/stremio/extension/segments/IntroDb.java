package io.github.viceroyy.stremio.extension.segments;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Segments from IntroDB, which knows shows and movies by IMDb id. */
final class IntroDb {
    static final String NAME = "IntroDB";
    private static final String[] FIELDS = {"intro", "recap", "outro", "post_credits"};
    private static final Category[] CATEGORIES = {Category.INTRO, Category.RECAP, Category.CREDITS, Category.POST_CREDITS};
    private static final Memo<JSONObject> METADATA = new Memo<>();

    private IntroDb() {
    }

    static List<Segment> load(Episode episode) throws Exception {
        if (episode.imdbId == null && episode.kitsuId != null && episode.metaUrl != null) {
            episode = episode.withImdbMapping(METADATA.get(episode.metaUrl, metadata(episode.metaUrl)));
        }
        if (episode.imdbId == null) return new ArrayList<>();

        String url = "https://api.introdb.app/segments?imdb_id=" + episode.imdbId + (episode.isMovie
                ? "&is_movie=true"
                : "&season=" + episode.season + "&episode=" + episode.episode);
        return parse(Http.getJson(url));
    }

    private static Memo.Loader<JSONObject> metadata(String url) {
        return () -> {
            Object response = Http.getJson(url);
            return response instanceof JSONObject ? (JSONObject) response : new JSONObject();
        };
    }

    static List<Segment> parse(Object response) {
        List<Segment> segments = new ArrayList<>();
        if (!(response instanceof JSONObject)) return segments;
        for (int i = 0; i < FIELDS.length; i++) {
            JSONObject segment = ((JSONObject) response).optJSONObject(FIELDS[i]);
            if (segment == null) continue;
            double start = segment.optDouble("start_sec");
            double end = segment.optDouble("end_sec");
            // False as well when either is missing, which reads as NaN.
            if (end > start) segments.add(new Segment(CATEGORIES[i], start, end, NAME));
        }
        return segments;
    }
}
