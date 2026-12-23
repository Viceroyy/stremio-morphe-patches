package io.github.viceroyy.stremio.extension.segments;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Blocking requests. */
public final class Http {
    private static final int TIMEOUT_MS = 10_000;

    private Http() {
    }

    /** The JSON value of a response: an object, an array, or {@link JSONObject#NULL}. */
    static Object getJson(String url) throws IOException, JSONException {
        return parse(request(url, TIMEOUT_MS, null, null));
    }

    static Object postJson(String url, String clientId, JSONObject body) throws IOException, JSONException {
        return parse(request(url, TIMEOUT_MS, clientId, body.toString().getBytes(StandardCharsets.UTF_8)));
    }

    public static byte[] getBytes(String url, int timeoutMs) throws IOException {
        return request(url, timeoutMs, null, null);
    }

    static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new AssertionError(e); // Every platform has UTF-8.
        }
    }

    private static Object parse(byte[] response) throws JSONException {
        return new JSONTokener(new String(response, StandardCharsets.UTF_8)).nextValue();
    }

    private static byte[] request(String url, int timeoutMs, String clientId, byte[] body) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(timeoutMs);
            connection.setReadTimeout(timeoutMs);
            if (clientId != null && !clientId.isEmpty()) connection.setRequestProperty("X-Client-ID", clientId);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body);
                }
            }

            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new IOException("HTTP " + status);

            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, connection.getContentLength()));
                byte[] buffer = new byte[8192];
                for (int count; (count = in.read(buffer)) >= 0; ) out.write(buffer, 0, count);
                return out.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }
}
