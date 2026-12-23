package io.github.viceroyy.stremio.patches.player

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

internal const val MPV_TYPE = "Ldev/jdtech/mpv/MPVLib;"

/** Updates the playback state. Its class is the player controller. */
internal object UpdatePlaybackStateFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(string("Subtitles auto sync requested: "))
)

internal object PlaybackStateToStringFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    filters = listOf(string("PlaybackState(error="), string(", textTracks="))
)

internal object PlayerStateToStringFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    filters = listOf(string("PlayerState(selected="), string(", metaItem="))
)

internal object TrackToStringFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
    filters = listOf(string("Track(type="), string(", embedded="))
)

/** Seeks to a time in milliseconds. */
internal object MpvSeekFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("J"),
    filters = listOf(
        string("time-pos"),
        methodCall(definingClass = MPV_TYPE, name = "setPropertyDouble")
    )
)

/** Position, buffered position and duration, reported by every engine to the controller. */
internal object PlaybackProgressFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("J", "J", "J"),
    custom = { _, classDef ->
        classDef.fields.any { it.type == UpdatePlaybackStateFingerprint.originalClassDef.type }
    }
)

/** Creates an engine and loads the stream into it. */
internal object LoadStreamFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lcom/stremio/core/types/resource/StreamDeepLinks\$ExternalPlayerLink;",
            name = "getStreaming"
        ),
        methodCall(
            opcode = Opcode.INVOKE_INTERFACE,
            parameters = listOf("Landroid/net/Uri;", "J"),
            returnType = "V"
        )
    )
)

internal object MainActivityOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/stremio/android/MainActivity;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;")
)
