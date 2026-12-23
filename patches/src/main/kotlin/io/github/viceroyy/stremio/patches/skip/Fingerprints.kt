package io.github.viceroyy.stremio.patches.skip

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall

/**
 * Composes one of the app's own segments on the seek bar, from its start and its width. The literal
 * is the key Compose generates from the place of the composable in the source code.
 */
internal object SeekBarSegmentFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("F", "F", "L", "I"),
    filters = listOf(literal(793761161))
)

/** Composes the seek bar's track, the app's segments, the progress and the thumb. */
internal object SeekBarContentFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"),
    filters = listOf(methodCall({ SeekBarSegmentFingerprint.originalMethod }))
)

internal object SkipSegmentsFeatureFingerprint : Fingerprint(
    definingClass = "Lio/github/viceroyy/stremio/extension/Features;",
    name = "skipSegments"
)
