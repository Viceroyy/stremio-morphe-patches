package io.github.viceroyy.stremio.patches.preview

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.literal

/**
 * Composes the seek bar. Its last parameters are the seek callback, the callback for the end of a
 * gesture, the composer and the changed flags. The literal is the key Compose generates from the
 * place of the composable in the source code.
 */
internal object SeekBarFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    filters = listOf(literal(-59502345))
)

internal object SeekBarPreviewsFeatureFingerprint : Fingerprint(
    definingClass = "Lio/github/viceroyy/stremio/extension/Features;",
    name = "seekBarPreviews"
)
