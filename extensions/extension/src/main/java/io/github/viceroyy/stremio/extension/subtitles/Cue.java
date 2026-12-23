package io.github.viceroyy.stremio.extension.subtitles;

/** When a subtitle line shows, in seconds. */
final class Cue {
    final double start;
    double end;

    Cue(double start, double end) {
        this.start = start;
        this.end = end;
    }
}
