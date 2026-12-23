package io.github.viceroyy.stremio.extension.ui;

import java.util.Arrays;

/** The entry for {@link SettingsPage} in the app's enum of settings pages, which 2.7.1 does not have. */
public final class SettingsSection {
    /** The page that the entry follows in the list. */
    private static final String PREVIOUS = "Playback";

    private static Enum<?> own;

    private SettingsSection() {
    }

    /** Injection point. Adds the entry to the enum's values, which are sorted by ordinal. */
    public static Enum<?>[] add(Enum<?>[] sections, Enum<?> section) {
        own = section;
        Enum<?>[] all = Arrays.copyOf(sections, sections.length + 1);
        all[sections.length] = section;
        return all;
    }

    /** Injection point. The values in the order of the list. */
    public static Enum<?>[] sort(Enum<?>[] sections) {
        Enum<?>[] sorted = sections.clone();
        int last = sorted.length - 1;
        for (int i = 0; i < last; i++) {
            if (!sorted[i].name().equals(PREVIOUS)) continue;
            System.arraycopy(sorted, i + 1, sorted, i + 2, last - i - 1);
            sorted[i + 1] = own;
            break;
        }
        return sorted;
    }

    /** Injection point. */
    public static boolean isOwn(Object section) {
        return section != null && section == own;
    }

    /** Injection point. The app has no icon for the new ordinal and fails without one, so it gets that of the first page. */
    public static int iconOrdinal(int ordinal) {
        return own != null && ordinal == own.ordinal() ? 0 : ordinal;
    }
}
