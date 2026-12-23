package io.github.viceroyy.stremio.patches.update

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import io.github.viceroyy.stremio.patches.shared.Constants.COMPATIBILITY_STREMIO_WITH_UPDATER

@Suppress("unused")
val disableUpdateCheckPatch = patch(
    name = "Disable update check",
    description = "Stops the app from looking for updates and asking to install them. " +
            "An official update cannot be installed over a patched app."
) {
    compatibleWith(COMPATIBILITY_STREMIO_WITH_UPDATER)

    execute {
        UpdatesItselfFingerprint.method.addInstructions(
            0,
            """
                const/4 v0, 0x0
                return v0
            """
        )
    }
}
