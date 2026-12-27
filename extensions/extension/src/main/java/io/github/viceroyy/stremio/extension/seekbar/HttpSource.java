package io.github.viceroyy.stremio.extension.seekbar;

import android.media.MediaDataSource;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Random access to a stream for the platform's decoder. The platform's own access opens a new connection
 * for every jump, several for each frame, and a remote server can take most of a second to answer one.
 * This reads whole blocks, so the connection stays usable for the next one, and keeps the blocks that were
 * read, so the index of the file is downloaded once.
 */
final class HttpSource extends MediaDataSource {
    /** Holds a keyframe or two of most videos, and downloads in a fraction of a second. */
    static final int BLOCK_BYTES = 512 << 10;
    /** 12 MB in total. */
    private static final int MAX_BLOCKS = 24;
    private static final int TIMEOUT_MS = 10_000;

    private final URL address;
    /** Where the address redirects to, so that only the first request takes the detour. */
    private URL resolved;
    private long size = -1;
    private volatile boolean closed;

    private final Map<Long, byte[]> blocks = new LinkedHashMap<Long, byte[]>(MAX_BLOCKS * 2, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Entry<Long, byte[]> eldest) {
            return size() > MAX_BLOCKS;
        }
    };

    HttpSource(String address) throws IOException {
        this.address = new URL(address);
        resolved = this.address;
    }

    @Override
    public synchronized long getSize() throws IOException {
        if (size < 0) block(0);
        return size;
    }

    @Override
    public synchronized int readAt(long position, byte[] buffer, int offset, int count) throws IOException {
        if (count == 0) return 0;
        if (position < 0 || position >= getSize()) return -1;

        int read = 0;
        while (read < count && position + read < size) {
            long at = position + read;
            byte[] block = block(at / BLOCK_BYTES);
            int from = (int) (at % BLOCK_BYTES);
            int length = Math.min(count - read, block.length - from);
            System.arraycopy(block, from, buffer, offset + read, length);
            read += length;
        }
        return read;
    }

    /** Ends a running read at its next block. Does not wait for it. */
    @Override
    public void close() {
        closed = true;
    }

    private byte[] block(long index) throws IOException {
        byte[] block = blocks.get(index);
        if (block != null) return block;

        try {
            block = download(resolved, index);
        } catch (IOException e) {
            // The target of a redirect can expire.
            if (closed || resolved == address) throw e;
            resolved = address;
            block = download(address, index);
        }
        blocks.put(index, block);
        return block;
    }

    private byte[] download(URL url, long index) throws IOException {
        if (closed) throw new IOException("closed");
        long start = index * BLOCK_BYTES;
        long end = start + BLOCK_BYTES;
        // Some servers announce more than they send for a range past the end.
        if (size >= 0) end = Math.min(end, size);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        boolean complete = false;
        try {
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            connection.setRequestProperty("Range", "bytes=" + start + '-' + (end - 1));
            // Compressed by the platform otherwise, and a range of that is of no use.
            connection.setRequestProperty("Accept-Encoding", "identity");
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_PARTIAL) throw new IOException("no ranges, HTTP " + status);
            size = sizeOf(connection.getHeaderField("Content-Range"));
            resolved = connection.getURL();

            byte[] block = new byte[(int) Math.min(BLOCK_BYTES, size - start)];
            try (InputStream in = connection.getInputStream()) {
                for (int read = 0; read < block.length; ) {
                    if (closed) throw new IOException("closed");
                    int count = in.read(block, read, block.length - read);
                    if (count < 0) throw new EOFException();
                    read += count;
                }
                complete = isAtEnd(in);
            }
            return block;
        } finally {
            if (!complete) connection.disconnect();
        }
    }

    /** The connection can be used again only once the end of the response was seen. */
    private static boolean isAtEnd(InputStream in) {
        try {
            return in.read() < 0;
        } catch (IOException e) {
            return false; // The block is whole all the same.
        }
    }

    /** The {@code 1000} of {@code bytes 0-99/1000}. */
    private static long sizeOf(String contentRange) throws IOException {
        try {
            long size = Long.parseLong(contentRange.substring(contentRange.lastIndexOf('/') + 1));
            if (size > 0) return size;
        } catch (RuntimeException ignored) {
            // Missing, or the server does not know the size.
        }
        throw new IOException("unknown size");
    }
}
