package io.github.viceroyy.stremio.extension.bridge;

/**
 * Parts of Compose and the app's own settings components. The patch replaces every method with a call
 * to the obfuscated original. Those that take a composer are composables.
 */
public final class Compose {
    private Compose() {
    }

    // ─── Runtime ──────────────────────────────────────────────────────────────

    /** {@code mutableStateOf(value)}. */
    public static Object stateOf(Object value) {
        throw notPatched();
    }

    /** Value of a state. What reads it while composing is composed again when it changes. */
    public static Object get(Object state) {
        throw notPatched();
    }

    public static void set(Object state, Object value) {
        throw notPatched();
    }

    /**
     * Makes a composable of a function that takes the composable's own arguments, the composer and the
     * change flags.
     *
     * @param key Identifies the composable, unique in the app.
     */
    public static Object composable(int key, Object function) {
        throw notPatched();
    }

    // ─── Settings components ──────────────────────────────────────────────────

    /** The column that holds the rows. Version 2.7.1 also shows the title, with an icon, above it. */
    public static void section(String title, Object content, Object composer) {
        throw notPatched();
    }

    /** A row with a switch. */
    public static void toggle(String label, boolean checked, Object onChange, Object composer) {
        throw notPatched();
    }

    /** A row with a text that opens a dialog to change it. */
    public static void textInput(String label, Object state, Object onChange, Object composer) {
        throw notPatched();
    }

    /** The line between groups of rows. Version 2.7.1 has none within a section. */
    public static void divider(Object composer) {
        throw notPatched();
    }

    private static UnsupportedOperationException notPatched() {
        return new UnsupportedOperationException("Not patched");
    }
}
