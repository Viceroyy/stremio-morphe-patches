package io.github.viceroyy.stremio.extension.segments;

/** A stretch of a video, in seconds. {@code end} is infinite for a segment that runs until the end. */
public final class Segment {
    public final Category category;
    public final double start;
    public final double end;
    public final String source;

    public Segment(Category category, double start, double end, String source) {
        this.category = category;
        this.start = start;
        this.end = end;
        this.source = source;
    }
}
