package io.github.viceroyy.stremio.extension.segments;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Segments from Anime-Skip. It indexes shows by AniList id only, which ARM maps Kitsu and IMDb ids to. */
final class AnimeSkip {
    static final String NAME = "Anime-Skip";
    private static final String API = "https://api.anime-skip.com/graphql";
    private static final String ARM = "https://arm.haglund.dev/api/v2/";
    private static final int MAX_EPISODE_CANDIDATES = 4;
    private static final String SHOWS_QUERY = "query ($id: String!) { findShowsByExternalId(service: ANILIST, serviceId: $id)"
            + " { episodes { id number season absoluteNumber } } }";
    private static final String TIMESTAMPS_QUERY = "query ($id: ID!) { findTimestampsByEpisodeId(episodeId: $id)"
            + " { at type { name } } }";
    private static final Memo<Object> MAPPINGS = new Memo<>();

    /** Canon, Must Watch and Unknown are content and have no category. */
    private static final Map<String, Category> TYPES = new HashMap<>();

    static {
        TYPES.put("intro", Category.INTRO);
        TYPES.put("new intro", Category.INTRO);
        TYPES.put("mixed intro", Category.MIXED_INTRO);
        TYPES.put("recap", Category.RECAP);
        TYPES.put("credits", Category.CREDITS);
        TYPES.put("new credits", Category.CREDITS);
        TYPES.put("mixed credits", Category.MIXED_CREDITS);
        TYPES.put("preview", Category.PREVIEW);
        TYPES.put("branding", Category.BRANDING);
        TYPES.put("title card", Category.TITLE_CARD);
        TYPES.put("transition", Category.TRANSITION);
        TYPES.put("filler", Category.FILLER);
    }

    private AnimeSkip() {
    }

    static List<Segment> load(Episode episode, String clientId) throws Exception {
        int aniList;
        int number;
        if (episode.kitsuId != null && episode.kitsuEpisode > 0) {
            Object ids = mapping("ids?source=kitsu&id=" + episode.kitsuId);
            aniList = ids instanceof JSONObject ? ((JSONObject) ids).optInt("anilist") : 0;
            number = episode.kitsuEpisode;
        } else if (episode.imdbId != null && !episode.isMovie) {
            aniList = aniListForSeason(mapping("imdb?id=" + episode.imdbId), episode.season);
            number = episode.episode;
        } else {
            return Collections.emptyList();
        }
        if (aniList == 0) return Collections.emptyList(); // Not anime.

        JSONArray shows = query(clientId, SHOWS_QUERY, String.valueOf(aniList), "findShowsByExternalId");
        for (int i = 0; i < shows.length(); i++) {
            JSONObject show = shows.optJSONObject(i);
            JSONArray episodes = show == null ? null : show.optJSONArray("episodes");
            if (episodes == null) continue;
            for (String id : matchEpisodes(episodes, number)) {
                List<Segment> segments = parse(query(clientId, TIMESTAMPS_QUERY, id, "findTimestampsByEpisodeId"));
                if (!segments.isEmpty()) return segments;
            }
        }
        return Collections.emptyList();
    }

    private static Object mapping(String path) throws Exception {
        return MAPPINGS.get(path, () -> Http.getJson(ARM + path));
    }

    /** The AniList entry for a season: entries split a show by TVDB, or else TMDB, season. 0 without one. */
    static int aniListForSeason(Object response, int season) {
        if (!(response instanceof JSONArray)) return 0;
        JSONArray entries = (JSONArray) response;
        int only = 0;
        int count = 0;
        int byTmdb = 0;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            int aniList = entry == null ? 0 : entry.optInt("anilist");
            if (aniList == 0) continue;
            if (entry.optInt("thetvdb-season", -1) == season) return aniList;
            if (byTmdb == 0 && entry.optInt("themoviedb-season", -1) == season) byTmdb = aniList;
            only = aniList;
            count++;
        }
        return byTmdb != 0 ? byTmdb : count == 1 ? only : 0;
    }

    /**
     * Ids of the episodes with a number, best first. Numbers are strings ("5", "5.5", "OVA 1") and
     * compare numerically, and {@code number} ranks above {@code absoluteNumber}. A show can list an
     * episode twice with timestamps on only one copy.
     */
    static List<String> matchEpisodes(JSONArray episodes, int number) {
        List<String> matches = new ArrayList<>();
        List<String> absolute = new ArrayList<>();
        for (int i = 0; i < episodes.length(); i++) {
            JSONObject episode = episodes.optJSONObject(i);
            if (episode == null) continue;
            if (episode.optDouble("number") == number) matches.add(episode.optString("id"));
            else if (episode.optDouble("absoluteNumber") == number) absolute.add(episode.optString("id"));
        }
        matches.addAll(absolute);
        return matches.subList(0, Math.min(matches.size(), MAX_EPISODE_CANDIDATES));
    }

    /** Each timestamp starts a segment that runs to the next one, or to the end. */
    static List<Segment> parse(JSONArray timestamps) {
        List<JSONObject> sorted = new ArrayList<>();
        for (int i = 0; i < timestamps.length(); i++) {
            JSONObject timestamp = timestamps.optJSONObject(i);
            if (timestamp != null && !Double.isNaN(timestamp.optDouble("at")) && timestamp.optJSONObject("type") != null) {
                sorted.add(timestamp);
            }
        }
        Collections.sort(sorted, (a, b) -> Double.compare(a.optDouble("at"), b.optDouble("at")));

        List<Segment> segments = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            JSONObject timestamp = sorted.get(i);
            Category category = TYPES.get(timestamp.optJSONObject("type").optString("name").toLowerCase(Locale.ROOT));
            double start = timestamp.optDouble("at");
            double end = i + 1 < sorted.size() ? sorted.get(i + 1).optDouble("at") : Double.POSITIVE_INFINITY;
            if (category != null && end > start) segments.add(new Segment(category, start, end, NAME));
        }
        return segments;
    }

    // The API asks for a client id by design but currently answers without one.
    private static JSONArray query(String clientId, String query, String id, String field) throws IOException, JSONException {
        Object response = Http.postJson(API, clientId, new JSONObject()
                .put("query", query)
                .put("variables", new JSONObject().put("id", id)));
        if (!(response instanceof JSONObject)) return new JSONArray();

        JSONArray errors = ((JSONObject) response).optJSONArray("errors");
        if (errors != null && errors.length() > 0) {
            JSONObject error = errors.optJSONObject(0);
            throw new IOException(error == null ? "GraphQL error" : error.optString("message", "GraphQL error"));
        }
        JSONObject data = ((JSONObject) response).optJSONObject("data");
        JSONArray result = data == null ? null : data.optJSONArray(field);
        return result == null ? new JSONArray() : result;
    }
}
