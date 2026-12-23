package io.github.viceroyy.stremio.extension.subtitles;

import android.content.Context;
import android.os.SystemClock;

import dev.jdtech.mpv.MPVLib;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Decodes the sound of a stretch of a stream, as fast as the stream downloads and apart from
 * playback. It uses the app's own mpv, which opens every stream the app plays and decodes every
 * audio format, whichever engine plays the video. Blocks, so it belongs on a background thread.
 */
final class AudioSampler implements Closeable {
    private static final int BYTES_PER_SAMPLE = 2;
    private static final int POLL_MS = 100;
    /** How long the stream may deliver nothing. */
    private static final int STALL_MS = 60_000;
    /** mpv also counts as idle right before it starts to load. */
    private static final int START_MS = 3000;

    interface Condition {
        boolean holds();
    }

    private final File file;
    private final MPVLib mpv;
    private final Condition wanted;
    private RandomAccessFile samples;
    private long position;

    /**
     * @param start  In seconds.
     * @param length In seconds.
     * @param wanted Checked while waiting. Reading ends once it no longer holds.
     */
    AudioSampler(Context context, String source, double start, double length, Condition wanted) throws IOException {
        this.wanted = wanted;
        file = new File(context.getCacheDir(), "stremio-patches-audio.pcm");
        if (file.exists() && !file.delete()) throw new IOException("the cache folder is not writable");

        mpv = MPVLib.create(context.getApplicationContext());
        if (mpv == null) throw new IOException("mpv could not start");
        option("vid", "no");
        option("sid", "no");
        option("ytdl", "no");
        option("idle", "yes");
        option("ao", "pcm");
        option("ao-pcm-file", file.getPath());
        option("ao-pcm-waveheader", "no");
        option("audio-format", "s16");
        option("audio-samplerate", String.valueOf(SpeechMatcher.RATE));
        option("audio-channels", "mono");
        option("start", "+" + start);
        option("length", String.valueOf(length));
        option("hr-seek", "yes"); // The first sample is exactly at the start.
        option("demuxer-max-bytes", String.valueOf(16 << 20));
        option("demuxer-max-back-bytes", "0");
        option("network-timeout", "30");
        // The app's player does the same: its mpv has no certificate store to check against.
        option("tls-verify", "no");
        mpv.init();
        mpv.command(new String[]{"loadfile", source});
    }

    private void option(String name, String value) {
        mpv.setOptionString(name, value);
    }

    /** The next samples, fewer at the end of the stretch, or null after it or when no longer wanted. */
    float[] read(int count) throws IOException {
        if (!wanted.holds()) return null;
        long needed = position + (long) count * BYTES_PER_SAMPLE;
        long changed = SystemClock.elapsedRealtime();
        long length = file.length();
        while (length < needed) {
            if (!wanted.holds()) return null;

            // Read before the length, so nothing written before the end is missed.
            boolean idle = Boolean.TRUE.equals(mpv.getPropertyBoolean("idle-active"));
            long now = SystemClock.elapsedRealtime();
            long updated = file.length();
            if (updated != length) {
                length = updated;
                changed = now;
                continue;
            }
            if (idle && (length > 0 || now - changed > START_MS)) {
                if (length == 0) throw new IOException("the sound could not be read");
                break;
            }
            if (now - changed > STALL_MS) throw new IOException("timed out");
            SystemClock.sleep(POLL_MS);
        }

        int available = (int) Math.min(count, (length - position) / BYTES_PER_SAMPLE);
        if (available <= 0) return null;
        byte[] bytes = new byte[available * BYTES_PER_SAMPLE];
        if (samples == null) samples = new RandomAccessFile(file, "r");
        samples.seek(position);
        samples.readFully(bytes);
        position += bytes.length;

        float[] values = new float[available];
        for (int i = 0; i < available; i++) {
            values[i] = (short) (bytes[2 * i] & 0xFF | bytes[2 * i + 1] << 8) / 32768f;
        }
        return values;
    }

    @Override
    public void close() throws IOException {
        mpv.destroy();
        if (samples != null) samples.close();
        file.delete();
    }
}
