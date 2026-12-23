package io.github.viceroyy.stremio.patches.subtitles

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import io.github.viceroyy.stremio.patches.player.playerHookPatch
import io.github.viceroyy.stremio.patches.settings.settingsPagePatch
import io.github.viceroyy.stremio.patches.shared.Constants.COMPATIBILITY_STREMIO

internal object SyncSubtitlesFeatureFingerprint : Fingerprint(
    definingClass = "Lio/github/viceroyy/stremio/extension/Features;",
    name = "syncSubtitles"
)

@Suppress("unused")
val syncSubtitlesPatch = patch(
    name = "Sync subtitles to speech",
    description = "Finds the delay of addon subtitles by matching their lines with the voices in the video.",
    default = true
) {
    compatibleWith(COMPATIBILITY_STREMIO)

    dependsOn(playerHookPatch, settingsPagePatch)

    execute {
        SyncSubtitlesFeatureFingerprint.method.returnEarly(true)
    }
}
