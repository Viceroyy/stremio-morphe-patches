package io.github.viceroyy.stremio.extension.segments;

import java.util.LinkedHashMap;
import java.util.Map;

/** Remembers the latest results. Failures are never stored, so they are tried again. */
final class Memo<V> {
    private static final int LIMIT = 32;

    interface Loader<V> {
        V load() throws Exception;
    }

    private final Map<String, V> values = new LinkedHashMap<String, V>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
            return size() > LIMIT;
        }
    };

    V get(String key, Loader<V> loader) throws Exception {
        synchronized (values) {
            V known = values.get(key);
            if (known != null) return known;
        }
        V loaded = loader.load();
        put(key, loaded);
        return loaded;
    }

    V peek(String key) {
        synchronized (values) {
            return values.get(key);
        }
    }

    void put(String key, V value) {
        synchronized (values) {
            values.put(key, value);
        }
    }
}
