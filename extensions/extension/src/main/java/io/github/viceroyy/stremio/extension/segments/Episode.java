package io.github.viceroyy.stremio.extension.segments;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The IMDb and Kitsu coordinates of a video. */
public final class Episode {
    private static final Pattern IMDB_ID = Pattern.compile("tt\\d{7,}");
    private static final Pattern IMDB_VIDEO = Pattern.compile("(tt\\d{7,})(?::(\\d+):(\\d+))?");
    private static final Pattern KITSU_VIDEO = Pattern.compile("kitsu:(\\d+)(?::(\\d+))?");
    private static final String MANIFEST = "/manifest.json";

    /** Identifies the video within the app. */
    public final String key;
    public final boolean isMovie;
    /** Null when the video has no usable IMDb coordinates. */
    public final String imdbId;
    /** 0 for a movie. */
    public final int season;
    public final int episode;
    /** Null when the video is not from Kitsu. */
    public final String kitsuId;
    /** 0 when unknown. */
    public final int kitsuEpisode;
    /** Address of the addon metadata, or null. */
    public final String metaUrl;
    private final String videoId;

    private Episode(String key, String videoId, boolean isMovie, String imdbId, int season, int episode,
                    String kitsuId, int kitsuEpisode, String metaUrl) {
        this.key = key;
        this.videoId = videoId;
        this.isMovie = isMovie;
        // A series needs both numbers.
        boolean usable = imdbId != null && (isMovie || (season > 0 && episode > 0));
        this.imdbId = usable ? imdbId : null;
        this.season = usable ? season : 0;
        this.episode = usable ? episode : 0;
        this.kitsuId = kitsuId;
        this.kitsuEpisode = kitsuEpisode;
        this.metaUrl = metaUrl;
    }

    /**
     * Cinemeta video ids carry season and episode ({@code tt…:S:E}), and Kitsu ids the episode.
     *
     * @param addonUrl The manifest address of the addon with the metadata, or null.
     */
    public static Episode of(String type, String id, String videoId, String addonUrl) {
        String metaUrl = null;
        if (addonUrl != null && addonUrl.startsWith("https://") && addonUrl.endsWith(MANIFEST)) {
            metaUrl = addonUrl.substring(0, addonUrl.length() - MANIFEST.length())
                    + "/meta/" + Http.encode(type) + '/' + Http.encode(id) + ".json";
        }

        Matcher imdb = IMDB_VIDEO.matcher(videoId);
        Matcher kitsu = KITSU_VIDEO.matcher(videoId);
        boolean isImdb = imdb.matches();
        boolean isKitsu = kitsu.matches();
        return new Episode(id + '|' + videoId, videoId, "movie".equals(type),
                isImdb ? imdb.group(1) : null,
                isImdb ? number(imdb.group(2)) : 0,
                isImdb ? number(imdb.group(3)) : 0,
                isKitsu ? kitsu.group(1) : null,
                isKitsu ? number(kitsu.group(2)) : 0,
                metaUrl);
    }

    /** This Kitsu video with the IMDb mapping that the Kitsu addon keeps in its metadata. */
    Episode withImdbMapping(JSONObject response) {
        JSONObject meta = response.optJSONObject("meta");
        if (meta == null || kitsuId == null) return this;

        String id = meta.optString("imdb_id");
        if (!IMDB_ID.matcher(id).matches()) return this;

        JSONArray videos = meta.optJSONArray("videos");
        for (int i = 0, count = videos == null ? 0 : videos.length(); i < count; i++) {
            JSONObject video = videos.optJSONObject(i);
            if (video != null && videoId.equals(video.optString("id"))) {
                return new Episode(key, videoId, isMovie, id, video.optInt("imdbSeason"), video.optInt("imdbEpisode"),
                        kitsuId, kitsuEpisode, metaUrl);
            }
        }
        return new Episode(key, videoId, isMovie, id, 0, 0, kitsuId, kitsuEpisode, metaUrl);
    }

    private static int number(String digits) {
        if (digits == null || digits.length() > 9) return 0;
        return Integer.parseInt(digits);
    }
}
