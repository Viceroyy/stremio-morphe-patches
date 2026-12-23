package io.github.viceroyy.stremio.extension.subtitles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Lines subtitles up with the voices in the audio.
 *
 * <p>Every 20 ms frame of 8 kHz mono sound gets a speech score: loudness, the strength of its voice
 * pitch and, above all, how much its bands swing at syllable rate, which music and noise do far
 * less. The delay whose subtitle on/off pattern separates high from low scores best is the right
 * one, and by how much it beats every other delay tells whether to trust it. The language of the
 * subtitles does not matter, only when someone talks.
 *
 * <p>Instances are not thread safe.
 */
final class SpeechMatcher {
    static final int RATE = 8000;
    private static final int HOP = 160;
    static final double FRAME_S = (double) HOP / RATE;
    private static final int FFT = 256;
    private static final int HALF = FFT / 2;
    /** FFT bins, 125–3440 Hz. */
    private static final int[] BAND_EDGES = {4, 6, 8, 10, 13, 16, 20, 25, 31, 38, 47, 58, 72, 90, 110};
    private static final int BANDS = BAND_EDGES.length - 1;
    /** Log band energies, log energy, voicing. */
    private static final int FIELDS = BANDS + 2;
    /** 80–350 Hz. */
    private static final int MIN_PITCH_LAG = 23;
    private static final int MAX_PITCH_LAG = 100;

    /** Delays tried either way. */
    private static final double SEARCH_S = 150;
    private static final double COARSE_S = 0.1;
    /** Delays this close to the best one are the same peak. */
    private static final double RIVAL_GUARD_S = 2;
    /** A handful of lines can fit anywhere by chance. */
    private static final int MIN_CUES = 15;
    /** Frames that may be missing between two pieces of one stretch. */
    private static final int MAX_GAP_FRAMES = 5;

    private static final double[] COSINE = new double[HALF];
    private static final double[] SINE = new double[HALF];
    private static final double[] HANN = new double[FFT];

    static {
        for (int i = 0; i < HALF; i++) {
            COSINE[i] = Math.cos(2 * Math.PI * i / FFT);
            SINE[i] = Math.sin(2 * Math.PI * i / FFT);
        }
        for (int i = 0; i < FFT; i++) HANN[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / FFT);
    }

    /** Analyzed sound. */
    static final class Piece {
        /** In seconds. */
        final double start;
        final int frames;
        final float[] fields;

        Piece(double start, int frames, float[] fields) {
            this.start = start;
            this.frames = frames;
            this.fields = fields;
        }
    }

    /** Gapless sound with a running sum of its speech scores. */
    static final class Stretch {
        final double start;
        final int frames;
        final double[] sums;

        Stretch(double start, int frames, double[] sums) {
            this.start = start;
            this.frames = frames;
            this.sums = sums;
        }
    }

    static final class Match {
        /** In seconds. */
        final double delay;
        final double rate;
        final double strength;
        /** How many times stronger it is than any other delay. */
        final double margin;

        Match(double delay, double rate, double strength, double margin) {
            this.delay = delay;
            this.rate = rate;
            this.strength = strength;
            this.margin = margin;
        }
    }

    private final double[] re = new double[FFT];
    private final double[] im = new double[FFT];
    private final double[] powerA = new double[HALF + 1];
    private final double[] powerB = new double[HALF + 1];

    /**
     * Both transforms have real input, so each run handles two frames at once.
     *
     * @param samples 8 kHz mono, between -1 and 1.
     */
    Piece analyze(double start, float[] samples) {
        int frames = (samples.length + HOP - 1) / HOP;
        float[] fields = new float[frames * FIELDS];
        for (int frame = 0; frame < frames; frame += 2) {
            int at = frame * HOP;
            for (int i = 0; i < FFT; i++) {
                re[i] = at + i < samples.length ? samples[at + i] * HANN[i] : 0;
                im[i] = at + HOP + i < samples.length ? samples[at + HOP + i] * HANN[i] : 0;
            }
            transform(re, im);
            for (int k = 0; k <= HALF; k++) {
                int m = (FFT - k) % FFT;
                double ar = (re[k] + re[m]) / 2, ai = (im[k] - im[m]) / 2;
                double br = (im[k] + im[m]) / 2, bi = (re[m] - re[k]) / 2;
                powerA[k] = ar * ar + ai * ai;
                powerB[k] = br * br + bi * bi;
            }
            boolean second = frame + 1 < frames;
            writeEnergies(fields, frame, powerA);
            if (second) writeEnergies(fields, frame + 1, powerB);

            // The transform of a magnitude spectrum peaks at the pitch period.
            for (int k = 0; k < FFT; k++) {
                int bin = k <= HALF ? k : FFT - k;
                re[k] = Math.sqrt(powerA[bin]);
                im[k] = Math.sqrt(powerB[bin]);
            }
            transform(re, im);
            double peakA = 0, peakB = 0;
            for (int lag = MIN_PITCH_LAG; lag <= MAX_PITCH_LAG; lag++) {
                if (re[lag] > peakA) peakA = re[lag];
                if (im[lag] > peakB) peakB = im[lag];
            }
            fields[frame * FIELDS + BANDS + 1] = (float) (peakA / (re[0] + 1e-6));
            if (second) fields[(frame + 1) * FIELDS + BANDS + 1] = (float) (peakB / (im[0] + 1e-6));
        }
        return new Piece(start, frames, fields);
    }

    private static void writeEnergies(float[] fields, int frame, double[] power) {
        double total = 0;
        for (int band = 0; band < BANDS; band++) {
            double sum = 0;
            for (int k = BAND_EDGES[band]; k < BAND_EDGES[band + 1]; k++) sum += power[k];
            fields[frame * FIELDS + band] = (float) Math.log10(sum + 1e-5);
            total += sum;
        }
        fields[frame * FIELDS + BANDS] = (float) Math.log10(total + 1e-5);
    }

    /** In-place radix-2 FFT. */
    private static void transform(double[] re, double[] im) {
        for (int i = 1, j = 0; i < FFT; i++) {
            int bit = HALF;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i];
                re[i] = re[j];
                re[j] = t;
                t = im[i];
                im[i] = im[j];
                im[j] = t;
            }
        }
        for (int size = 2; size <= FFT; size <<= 1) {
            int half = size >> 1;
            int stride = FFT / size;
            for (int base = 0; base < FFT; base += size) {
                for (int k = 0; k < half; k++) {
                    double c = COSINE[k * stride], s = -SINE[k * stride];
                    int a = base + k, b = a + half;
                    double x = re[b] * c - im[b] * s, y = re[b] * s + im[b] * c;
                    re[b] = re[a] - x;
                    im[b] = im[a] - y;
                    re[a] += x;
                    im[a] += y;
                }
            }
        }
    }

    /** Joins pieces into gapless stretches. */
    static List<Stretch> stretches(List<Piece> pieces) {
        List<Piece> sorted = new ArrayList<>(pieces);
        Collections.sort(sorted, (a, b) -> Double.compare(a.start, b.start));

        List<Stretch> stretches = new ArrayList<>();
        for (int from = 0, to; from < sorted.size(); from = to) {
            int first = firstFrame(sorted.get(from));
            int end = first + sorted.get(from).frames;
            to = from + 1;
            while (to < sorted.size() && firstFrame(sorted.get(to)) - end <= MAX_GAP_FRAMES) {
                end = firstFrame(sorted.get(to)) + sorted.get(to).frames;
                to++;
            }

            int frames = end - first;
            float[] fields = new float[frames * FIELDS];
            for (Piece piece : sorted.subList(from, to)) {
                int at = (firstFrame(piece) - first) * FIELDS;
                System.arraycopy(piece.fields, 0, fields, at, Math.min(piece.fields.length, fields.length - at));
            }
            stretches.add(new Stretch(first * FRAME_S, frames, runningSum(speechScore(frames, fields))));
        }
        return stretches;
    }

    private static int firstFrame(Piece piece) {
        return (int) Math.round(piece.start / FRAME_S);
    }

    /** Speech score of every frame of one stretch. */
    private static float[] speechScore(int frames, float[] fields) {
        float[] swing = new float[frames];
        for (int band = 0; band < BANDS; band++) {
            double[] sums = runningSum(column(frames, fields, band));
            float[] fast = smooth(sums, 2), slow = smooth(sums, 20);
            for (int i = 0; i < frames; i++) {
                double difference = (double) fast[i] - slow[i];
                swing[i] = (float) (swing[i] + difference * difference);
            }
        }
        for (int i = 0; i < frames; i++) swing[i] = (float) Math.log10(swing[i] + 0.01);

        float[] loudness = normalize(column(frames, fields, BANDS), 500);
        float[] syllables = normalize(smooth(runningSum(swing), 10), 1500);
        float[] voicing = normalize(column(frames, fields, BANDS + 1), 1500);
        float[] score = new float[frames];
        for (int i = 0; i < frames; i++) score[i] = (float) ((double) loudness[i] + syllables[i] + voicing[i]);
        return normalize(score, 1500);
    }

    private static float[] column(int frames, float[] fields, int field) {
        float[] values = new float[frames];
        for (int i = 0; i < frames; i++) values[i] = fields[i * FIELDS + field];
        return values;
    }

    /** With running sums, any window average costs two reads. */
    private static double[] runningSum(float[] values) {
        double[] sums = new double[values.length + 1];
        for (int i = 0; i < values.length; i++) sums[i + 1] = sums[i] + values[i];
        return sums;
    }

    private static float[] smooth(double[] sums, int reach) {
        int n = sums.length - 1;
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            int from = Math.max(0, i - reach), to = Math.min(n, i + reach + 1);
            out[i] = (float) ((sums[to] - sums[from]) / (to - from));
        }
        return out;
    }

    /** Deviation from the local average, in units of its spread, clamped. */
    private static float[] normalize(float[] values, int reach) {
        float[] out = smooth(runningSum(values), reach);
        double variance = 0;
        for (int i = 0; i < out.length; i++) {
            out[i] = (float) ((double) values[i] - out[i]);
            variance += (double) out[i] * out[i];
        }
        double spread = Math.sqrt(variance / out.length);
        if (!(spread > 0)) spread = 1;
        for (int i = 0; i < out.length; i++) out[i] = (float) Math.max(-2.5, Math.min(2.5, out[i] / spread));
        return out;
    }

    /**
     * How well one delay separates speech from silence. A cue at {@code c} shows at
     * {@code pivot + (c - pivot + delay) * rate}.
     */
    private static double separation(List<Stretch> stretches, int totalFrames, double totalSum, List<Cue> cues,
                                     double pivot, double delay, double rate) {
        double on = 0, inside = 0;
        int heard = 0;
        for (int s = 0; s < stretches.size(); s++) {
            Stretch stretch = stretches.get(s);
            // First cue that ends inside the stretch.
            double cueStart = pivot - delay + (stretch.start - pivot) / rate;
            int low = 0, high = cues.size();
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (cues.get(middle).end <= cueStart) low = middle + 1;
                else high = middle;
            }
            int last = 0;
            for (int i = low; i < cues.size(); i++) {
                Cue cue = cues.get(i);
                int from = Math.max(last, frameAt(pivot + (cue.start - pivot + delay) * rate - stretch.start));
                if (from >= stretch.frames) break;
                int to = Math.min(stretch.frames, frameAt(pivot + (cue.end - pivot + delay) * rate - stretch.start));
                if (to <= from) continue;
                heard++;
                on += to - from;
                inside += stretch.sums[to] - stretch.sums[from];
                last = to;
            }
        }
        double off = totalFrames - on;
        if (heard < MIN_CUES || on < totalFrames * 0.05 || off < totalFrames * 0.05) return 0;
        return (inside / on - (totalSum - inside) / off) * Math.sqrt(on * off / totalFrames / 50);
    }

    private static int frameAt(double seconds) {
        return (int) Math.floor(seconds / FRAME_S + 0.5);
    }

    /** The delay that fits best around {@code pivot}. */
    static Match match(List<Stretch> stretches, List<Cue> cues, double pivot, double rate) {
        int totalFrames = 0;
        double totalSum = 0;
        for (Stretch stretch : stretches) {
            totalFrames += stretch.frames;
            totalSum += stretch.sums[stretch.frames];
        }

        int steps = (int) Math.round(SEARCH_S / COARSE_S);
        double[] scores = new double[2 * steps + 1];
        int best = 0;
        for (int i = 0; i < scores.length; i++) {
            scores[i] = separation(stretches, totalFrames, totalSum, cues, pivot, (i - steps) * COARSE_S, rate);
            if (scores[i] > scores[best]) best = i;
        }

        double rival = 0.1;
        double guard = RIVAL_GUARD_S / COARSE_S;
        for (int i = 0; i < scores.length; i++) {
            if (Math.abs(i - best) > guard && scores[i] > rival) rival = scores[i];
        }

        double delay = (best - steps) * COARSE_S;
        double strength = scores[best];
        for (int step = -4; step <= 4; step++) {
            double fine = (best - steps) * COARSE_S + step * FRAME_S;
            double score = separation(stretches, totalFrames, totalSum, cues, pivot, fine, rate);
            if (score > strength) {
                strength = score;
                delay = fine;
            }
        }
        return new Match(delay, rate, strength, strength / rival);
    }
}
