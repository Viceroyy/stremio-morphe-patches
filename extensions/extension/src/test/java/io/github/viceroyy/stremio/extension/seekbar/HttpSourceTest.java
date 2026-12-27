package io.github.viceroyy.stremio.extension.seekbar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import okio.Buffer;

public class HttpSourceTest {
    private static final int BLOCK = HttpSource.BLOCK_BYTES;

    private byte[] file = new byte[3 * BLOCK + 1000];
    private final MockWebServer server = new MockWebServer();
    private volatile int redirects;
    private volatile boolean expired;

    @Before
    public void start() throws IOException {
        new Random(1).nextBytes(file);
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                switch (request.getPath()) {
                    case "/redirect":
                        redirects++;
                        expired = false;
                        return new MockResponse().setResponseCode(302).setHeader("Location", server.url("/video"));
                    case "/overlong":
                        return overlong(request.getHeader("Range"));
                    case "/plain":
                        return new MockResponse().setBody("no ranges");
                    default:
                        return expired ? new MockResponse().setResponseCode(403) : part(request.getHeader("Range"));
                }
            }
        });
        server.start();
    }

    private MockResponse part(String range) {
        String[] ends = range.substring("bytes=".length()).split("-");
        int from = Integer.parseInt(ends[0]);
        int to = Math.min(file.length, Integer.parseInt(ends[1]) + 1);
        return new MockResponse().setResponseCode(206)
                .setHeader("Content-Range", "bytes " + from + '-' + (to - 1) + '/' + file.length)
                .setBody(new Buffer().write(file, from, to - from));
    }

    /** Announces the whole requested range, and ends the connection where the file ends. */
    private MockResponse overlong(String range) {
        String[] ends = range.substring("bytes=".length()).split("-");
        return part(range)
                .setHeader("Content-Length", Integer.parseInt(ends[1]) - Integer.parseInt(ends[0]) + 1)
                .setSocketPolicy(SocketPolicy.DISCONNECT_AT_END);
    }

    @After
    public void stop() throws IOException {
        server.shutdown();
    }

    private HttpSource open(String path) throws IOException {
        return new HttpSource(server.url(path).toString());
    }

    private void assertReads(HttpSource source, int position, int count) throws IOException {
        byte[] buffer = new byte[count + 2];
        int expected = Math.min(count, file.length - position);
        assertEquals(expected, source.readAt(position, buffer, 1, count));
        assertArrayEquals(Arrays.copyOfRange(file, position, position + expected),
                Arrays.copyOfRange(buffer, 1, 1 + expected));
    }

    @Test
    public void readsAnyPartOverOneConnection() throws Exception {
        HttpSource source = open("/video");
        assertEquals(file.length, source.getSize());
        assertReads(source, 2 * BLOCK + 5, 100);
        assertReads(source, BLOCK - 50, 100);
        assertReads(source, file.length - 10, 100);
        assertReads(source, 0, file.length);
        assertEquals(-1, source.readAt(file.length, new byte[1], 0, 1));

        assertEquals("each block is downloaded once", 4, server.getRequestCount());
        for (int i = 0; i < 4; i++) assertEquals("on the same connection", i, server.takeRequest().getSequenceNumber());
    }

    @Test
    public void followsARedirectOnceUntilItExpires() throws IOException {
        HttpSource source = open("/redirect");
        assertReads(source, 0, 10);
        assertReads(source, BLOCK, 10);
        assertEquals(1, redirects);

        expired = true;
        assertReads(source, 2 * BLOCK, 10);
        assertEquals(2, redirects);
    }

    @Test
    public void doesNotAskForMoreThanTheFile() throws Exception {
        HttpSource source = open("/video");
        assertReads(source, 0, 10);
        assertReads(source, file.length - 10, 10);
        server.takeRequest();
        assertEquals("bytes=" + 3 * BLOCK + '-' + (file.length - 1), server.takeRequest().getHeader("Range"));
    }

    @Test
    public void readsAFileSmallerThanABlockFromAnOverlongAnswer() throws IOException {
        file = Arrays.copyOf(file, 1000);
        assertReads(open("/overlong"), 0, 1000);
    }

    @Test
    public void failsWithoutRanges() throws IOException {
        HttpSource source = open("/plain");
        assertThrows(IOException.class, source::getSize);
    }

    @Test
    public void doesNotReadOnceClosed() throws IOException {
        HttpSource source = open("/video");
        source.close();
        assertThrows(IOException.class, source::getSize);
        assertEquals(0, server.getRequestCount());
    }
}
