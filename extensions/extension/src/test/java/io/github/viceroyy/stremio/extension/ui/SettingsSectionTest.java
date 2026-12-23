package io.github.viceroyy.stremio.extension.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SettingsSectionTest {
    private enum Section { Account, Playback, Server, About, Patches }

    @Test
    public void followsPlaybackInTheListAndIsLastInTheValues() {
        Section[] original = {Section.Account, Section.Playback, Section.Server, Section.About};

        Enum<?>[] values = SettingsSection.add(original, Section.Patches);
        assertArrayEquals(Section.values(), values);
        // The patch casts the results back to the enum's own array type.
        assertEquals(Section[].class, values.getClass());

        Enum<?>[] list = SettingsSection.sort(values);
        assertArrayEquals(new Section[]{Section.Account, Section.Playback, Section.Patches, Section.Server, Section.About}, list);
        assertEquals(Section[].class, list.getClass());

        assertTrue(SettingsSection.isOwn(Section.Patches));
        assertFalse(SettingsSection.isOwn(Section.About));
        assertFalse(SettingsSection.isOwn(null));
        assertEquals(0, SettingsSection.iconOrdinal(4));
        assertEquals(3, SettingsSection.iconOrdinal(3));
    }
}
