package io.github.viceroyy.stremio.extension.subtitles;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.GZIPOutputStream;

public class CueParserTest {
    private static final String SRT = "1\r\n00:00:01,500 --> 00:00:03,000\r\nÇa va ?\r\n\r\n"
            + "2\r\n00:00:02,000 --> 00:00:04,000\r\nOverlaps\r\n\r\n"
            + "3\r\n00:00:10,000 --> 00:00:12,000\r\n[door slams]\r\n\r\n"
            + "4\r\n01:00:00,000 --> 01:00:01,250\r\n<i>Bye</i>\r\n";

    private static String describe(List<Cue> cues) {
        StringBuilder text = new StringBuilder();
        for (Cue cue : cues) text.append(cue.start).append('-').append(cue.end).append(';');
        return text.toString();
    }

    @Test
    public void readsSrtInAnyEncoding() throws Exception {
        String expected = "1.5-4.0;3600.0-3601.25;";
        assertEquals(expected, describe(CueParser.parse(SRT)));
        assertEquals(expected, describe(CueParser.parse(SRT.getBytes(StandardCharsets.UTF_8))));
        assertEquals(expected, describe(CueParser.parse(SRT.getBytes(StandardCharsets.ISO_8859_1))));
        assertEquals(expected, describe(CueParser.parse(('\uFEFF' + SRT).getBytes(StandardCharsets.UTF_16LE))));

        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(zipped)) {
            out.write(SRT.getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(expected, describe(CueParser.parse(zipped.toByteArray())));
    }

    @Test
    public void readsWebVttAndAss() {
        assertEquals("61.2-63.0;", describe(CueParser.parse("WEBVTT\n\n01:01.200 --> 01:03.000 line:0\nHi\n")));
        assertEquals("61.25-63.0;", describe(CueParser.parse(
                "Dialogue: 0,0:01:01.25,0:01:03.00,Default,,0,0,0,,{\\an8}Hi, there\n"
                        + "Dialogue: 0,0:02:00.00,0:02:03.00,Default,,0,0,0,,♪ la la ♪\n")));
    }
}
