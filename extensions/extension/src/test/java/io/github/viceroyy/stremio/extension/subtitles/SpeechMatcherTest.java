package io.github.viceroyy.stremio.extension.subtitles;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Synthetic voices: a gliding pitch with harmonics that swells four times a second, over noise and a tone. */
public class SpeechMatcherTest {
    private static final int LENGTH_S = 240;
    private static final int PIECE_S = 4;

    private final List<Cue> spoken = new ArrayList<>();
    private final List<SpeechMatcher.Piece> pieces = new ArrayList<>();

    @Before
    public void speak() {
        Random random = new Random(7);
        for (double time = 1; time < LENGTH_S - 5; ) {
            double end = time + 1 + random.nextDouble() * 3;
            spoken.add(new Cue(time, end));
            time = end + 0.6 + random.nextDouble() * 4;
        }

        float[] samples = new float[LENGTH_S * SpeechMatcher.RATE];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (float) ((random.nextDouble() - 0.5) * 0.02
                    + 0.03 * Math.sin(2 * Math.PI * 440 * i / SpeechMatcher.RATE));
        }
        for (Cue cue : spoken) {
            for (int i = (int) (cue.start * SpeechMatcher.RATE); i < cue.end * SpeechMatcher.RATE; i++) {
                double time = (double) i / SpeechMatcher.RATE;
                double voice = 0;
                for (int harmonic = 1; harmonic < 12; harmonic++) {
                    voice += Math.sin(2 * Math.PI * (130 + 15 * Math.sin(3 * time)) * harmonic * time) / harmonic;
                }
                samples[i] += (float) (0.12 * Math.max(0, Math.sin(2 * Math.PI * 4 * (time - cue.start))) * voice);
            }
        }

        SpeechMatcher matcher = new SpeechMatcher();
        int length = PIECE_S * SpeechMatcher.RATE;
        for (int i = 0; i < LENGTH_S / PIECE_S; i++) {
            pieces.add(matcher.analyze(i * PIECE_S, Arrays.copyOfRange(samples, i * length, (i + 1) * length)));
        }
    }

    private List<Cue> shifted(double seconds, double rate) {
        List<Cue> cues = new ArrayList<>();
        for (Cue cue : spoken) cues.add(new Cue(cue.start / rate + seconds, cue.end / rate + seconds));
        return cues;
    }

    @Test
    public void findsTheDelay() {
        for (double shift : new double[]{-42.6, 0, 7.34}) {
            SpeechMatcher.Match match = SpeechMatcher.match(SpeechMatcher.stretches(pieces), shifted(shift, 1), 40, 1);
            assertEquals(-shift, match.delay, 0.1);
            assertTrue("margin " + match.margin, match.margin > 1.6);
        }
    }

    @Test
    public void findsTheDelayAroundAGap() {
        pieces.subList(20, 26).clear();
        List<SpeechMatcher.Stretch> stretches = SpeechMatcher.stretches(pieces);
        assertEquals(2, stretches.size());
        assertEquals(-3, SpeechMatcher.match(stretches, shifted(3, 1), 40, 1).delay, 0.1);
    }

    @Test
    public void onlyTheRightFrameRateFits() {
        double rate = 25 / 23.976;
        List<SpeechMatcher.Stretch> stretches = SpeechMatcher.stretches(pieces);
        List<Cue> cues = shifted(0, rate);
        SpeechMatcher.Match match = SpeechMatcher.match(stretches, cues, 0, rate);
        assertEquals(0, match.delay, 0.1);
        assertTrue(match.strength > 2 * SpeechMatcher.match(stretches, cues, 0, 1).strength);
    }
}
