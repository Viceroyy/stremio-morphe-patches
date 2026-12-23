package io.github.viceroyy.stremio.extension.subtitles;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/** Reads the timing of the spoken lines of SRT, WebVTT and ASS files. */
final class CueParser {
    private static final int MAX_CUE_S = 30;
    private static final String CLOCK = "(?:(\\d+):)?(\\d{1,2}):(\\d{2})[,.](\\d{1,3})";
    private static final Pattern TIMING = Pattern.compile(CLOCK + "\\s*-->\\s*" + CLOCK);
    private static final String ASS_CLOCK = "(\\d+):(\\d{2}):(\\d{2})\\.(\\d{2})";
    private static final Pattern DIALOGUE = Pattern.compile(
            "Dialogue:[^,]*,\\s*" + ASS_CLOCK + ",\\s*" + ASS_CLOCK + ",(?:[^,]*,){6}(.*)");
    private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n?|\\n");
    private static final Pattern MARKUP = Pattern.compile("<[^>]*>|\\{[^}]*\\}|\\\\[Nnh]");
    /** Sounds and lyrics ("[door slams]", "♪ …") say nothing about speech. */
    private static final Pattern NOT_SPOKEN = Pattern.compile("\\[[^\\]]*\\]|\\([^)]*\\)|[♪♫#][^♪♫#]*[♪♫#]?");
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]");

    private CueParser() {
    }

    static List<Cue> parse(byte[] file) throws IOException {
        return parse(decode(file));
    }

    /** The cues sorted by start, and merged where they overlap. */
    static List<Cue> parse(String text) {
        String[] lines = LINE_BREAK.split(text, -1);
        List<Cue> cues = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            if (line.contains("-->")) {
                Matcher timing = TIMING.matcher(line);
                if (!timing.find()) continue;
                StringBuilder words = new StringBuilder();
                while (i + 1 < lines.length && !lines[i + 1].trim().isEmpty()) words.append(lines[++i]).append(' ');
                add(cues, seconds(timing, 1), seconds(timing, 5), words);
            } else if (line.startsWith("Dialogue:")) {
                Matcher dialogue = DIALOGUE.matcher(line);
                if (dialogue.matches()) add(cues, seconds(dialogue, 1), seconds(dialogue, 5), dialogue.group(9));
            }
        }

        Collections.sort(cues, (a, b) -> Double.compare(a.start, b.start));
        List<Cue> merged = new ArrayList<>(cues.size());
        Cue last = null;
        for (Cue cue : cues) {
            if (last != null && cue.start <= last.end) {
                last.end = Math.max(last.end, cue.end);
            } else {
                merged.add(cue);
                last = cue;
            }
        }
        return merged;
    }

    private static void add(List<Cue> cues, double start, double end, CharSequence words) {
        if (end <= start || end - start >= MAX_CUE_S) return;
        String spoken = NOT_SPOKEN.matcher(MARKUP.matcher(words).replaceAll(" ")).replaceAll("");
        if (WORD.matcher(spoken).find()) cues.add(new Cue(start, end));
    }

    /** Four groups from {@code group}: hours, minutes, seconds and the decimals of the seconds. */
    private static double seconds(Matcher time, int group) {
        String hours = time.group(group);
        return (hours == null ? 0 : Double.parseDouble(hours) * 3600)
                + Integer.parseInt(time.group(group + 1)) * 60
                + Double.parseDouble(time.group(group + 2) + '.' + time.group(group + 3));
    }

    /**
     * Only the timing and whether a line has letters matter, so a file in an unknown 8-bit encoding
     * reads well enough as Latin-1.
     */
    private static String decode(byte[] file) throws IOException {
        if (file.length > 2 && file[0] == 0x1F && file[1] == (byte) 0x8B) file = unzip(file);
        if (file.length > 1) {
            Charset wide = file[0] == (byte) 0xFF && file[1] == (byte) 0xFE ? StandardCharsets.UTF_16LE
                    : file[0] == (byte) 0xFE && file[1] == (byte) 0xFF ? StandardCharsets.UTF_16BE : null;
            if (wide != null) return new String(file, wide);
        }
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(file)).toString();
        } catch (CharacterCodingException e) {
            return new String(file, StandardCharsets.ISO_8859_1);
        }
    }

    private static byte[] unzip(byte[] file) throws IOException {
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(file))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(file.length * 4);
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) >= 0; ) out.write(buffer, 0, count);
            return out.toByteArray();
        }
    }
}
