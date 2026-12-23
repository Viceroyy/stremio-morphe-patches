package io.github.viceroyy.stremio.patches.player

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import io.github.viceroyy.stremio.patches.shared.Constants.EXTENSION_PACKAGE
import io.github.viceroyy.stremio.patches.shared.fieldPrintedAfter
import io.github.viceroyy.stremio.patches.shared.hasSignature
import io.github.viceroyy.stremio.patches.shared.indexOfFirst
import io.github.viceroyy.stremio.patches.shared.instructions

private const val BRIDGE = "$EXTENSION_PACKAGE/bridge"
private const val CONTROLLER_INTERFACE = "$BRIDGE/PlayerController;"
private const val ENGINE_INTERFACE = "$BRIDGE/PlayerEngine;"
private const val MPV_ENGINE_INTERFACE = "$BRIDGE/MpvEngine;"
private const val PLAYBACK_STATE_INTERFACE = "$BRIDGE/PlaybackState;"
private const val PLAYER_STATE_INTERFACE = "$BRIDGE/PlayerState;"
private const val TRACK_INTERFACE = "$BRIDGE/PlayerTrack;"

private const val SESSION_CLASS = "$EXTENSION_PACKAGE/PlaybackSession;"
private const val OVERLAY_CLASS = "$EXTENSION_PACKAGE/ui/Overlay;"

private const val SUBTITLE_TYPE = "Lcom/stremio/core/types/subtitle/Subtitle;"

/**
 * Gives the extension access to the player.
 * The app's names are obfuscated, so app classes get readable interfaces.
 */
internal val playerHookPatch = patch {
    extendWith("extensions/extension.mpe")

    execute {
        val controllerClass = UpdatePlaybackStateFingerprint.classDef

        // Player controller.
        val getEngine = controllerClass.methods.single { method ->
            method.parameterTypes.isEmpty() && classDefByOrNull(method.returnType)
                ?.let { AccessFlags.INTERFACE.isSet(it.accessFlags) } == true
        }
        val setSubtitleDelay = controllerClass.methods.single { it.name != "<init>" && it.hasSignature("V", "J") }
        val (viewModelField, findSubtitle) = controllerClass.fields.firstNotNullOfOrNull { field ->
            classDefByOrNull(field.type)?.methods
                ?.singleOrNull { it.hasSignature(SUBTITLE_TYPE, null) }
                ?.let { field to it }
        } ?: throw PatchException("The controller has no view model that finds subtitles")
        val trackType = findSubtitle.parameterTypes.single().toString()

        controllerClass.apply {
            addPatchInterface(CONTROLLER_INTERFACE, "patch_getEngine", getEngine)
            addPatchInterface(CONTROLLER_INTERFACE, "patch_setSubtitleDelay", setSubtitleDelay)
            addPatchInterface(
                CONTROLLER_INTERFACE,
                "patch_getPlaybackState",
                """
                    move-object v0, p0
                    ${setSubtitleDelay.readStateSmali()}
                    return-object v0
                """
            )
            addPatchInterface(
                CONTROLLER_INTERFACE,
                "patch_getPlayerState",
                """
                    iget-object v0, p0, $viewModelField
                    ${findSubtitle.readStateSmali()}
                    return-object v0
                """
            )
            addPatchInterface(
                CONTROLLER_INTERFACE,
                "patch_findSubtitle",
                """
                    iget-object v0, p0, $viewModelField
                    check-cast p1, $trackType
                    invoke-virtual { v0, p1 }, $findSubtitle
                    move-result-object v0
                    return-object v0
                """
            )
        }

        // States.
        PlaybackStateToStringFingerprint.let {
            val toString = it.method
            it.classDef.apply {
                addPatchInterface(PLAYBACK_STATE_INTERFACE, "patch_getTextTracks", toString.fieldPrintedAfter(", textTracks=", "Ljava/util/List;"))
                addPatchInterface(PLAYBACK_STATE_INTERFACE, "patch_getSubtitleDelay", toString.fieldPrintedAfter(", subtitlesDelay=", "J"))
                addPatchInterface(PLAYBACK_STATE_INTERFACE, "patch_getSubtitleSyncOffset", toString.fieldPrintedAfter(", subtitlesSyncOffset=", "J"))
            }
        }
        PlayerStateToStringFingerprint.let {
            val toString = it.method
            it.classDef.apply {
                addPatchInterface(
                    PLAYER_STATE_INTERFACE,
                    "patch_getSelected",
                    toString.fieldPrintedAfter("PlayerState(selected=", "Lcom/stremio/core/models/Player\$Selected;")
                )
                addPatchInterface(
                    PLAYER_STATE_INTERFACE,
                    "patch_getMetaItem",
                    toString.fieldPrintedAfter(", metaItem=", "Lcom/stremio/core/types/resource/MetaItem;")
                )
                addPatchInterface(
                    PLAYER_STATE_INTERFACE,
                    "patch_getCurrentVideo",
                    toString.fieldPrintedAfter(", currentVideo=", "Lcom/stremio/core/types/resource/Video;")
                )
            }
        }
        TrackToStringFingerprint.let {
            if (it.classDef.type != trackType) throw PatchException("Subtitles are found by $trackType and not by a track")
            val toString = it.method
            it.classDef.apply {
                addPatchInterface(TRACK_INTERFACE, "patch_isSelected", toString.fieldPrintedAfter(", selected=", "Z"))
                addPatchInterface(TRACK_INTERFACE, "patch_getUri", toString.fieldPrintedAfter(", uri=", "Landroid/net/Uri;"))
            }
        }

        // Engines. The methods are added to the interface that all engines implement.
        val seekName = MpvSeekFingerprint.method.name
        mutableClassDefBy(getEngine.returnType).apply {
            val seek = methods.single { it.name == seekName && it.hasSignature("V", "J") }
            val position = methods.single { it.name != "getDuration" && it.hasSignature("J") }
            addPatchInterface(ENGINE_INTERFACE, "patch_getPosition", position)
            addPatchInterface(ENGINE_INTERFACE, "patch_getDuration", methods.single { it.name == "getDuration" && it.hasSignature("J") })
            addPatchInterface(ENGINE_INTERFACE, "patch_isPlaying", methods.single { it.name == "isPlaying" && it.hasSignature("Z") })
            addPatchInterface(ENGINE_INTERFACE, "patch_getSpeed", methods.single { it.hasSignature("F") })
            addPatchInterface(ENGINE_INTERFACE, "patch_seekTo", seek)
        }
        MpvSeekFingerprint.classDef.apply {
            addPatchInterface(MPV_ENGINE_INTERFACE, "patch_getMpv", fields.single { it.type == MPV_TYPE })
        }

        // Playback events.
        PlaybackProgressFingerprint.let {
            val controllerField = it.classDef.fields.single { field -> field.type == controllerClass.type }
            it.method.addInstructions(
                0,
                """
                    iget-object t0, p0, $controllerField
                    invoke-static { t0 }, $SESSION_CLASS->onProgress($CONTROLLER_INTERFACE)V
                """
            )
        }
        LoadStreamFingerprint.let {
            val loadIndex = it.instructionMatches.last().index
            val uriRegister = it.method.getInstruction<FiveRegisterInstruction>(loadIndex).registerD
            it.method.addInstructions(loadIndex, "invoke-static { v$uriRegister }, $SESSION_CLASS->onLoad(Landroid/net/Uri;)V")
        }

        // Activity.
        MainActivityOnCreateFingerprint.let {
            it.method.addInstructions(0, "invoke-static { p0 }, $OVERLAY_CLASS->onCreate(Landroid/app/Activity;)V")
            it.classDef.addMethod(
                name = "dispatchTouchEvent",
                returnType = "Z",
                parameters = listOf("Landroid/view/MotionEvent;"),
                smali = """
                    invoke-static { p1 }, $OVERLAY_CLASS->onTouch(Landroid/view/MotionEvent;)V
                    invoke-super { p0, p1 }, ${it.classDef.superclass}->dispatchTouchEvent(Landroid/view/MotionEvent;)Z
                    move-result v0
                    return v0
                """
            )
        }
    }
}

/**
 * Smali that replaces the object in `v0` with the state it holds in a flow, taken from a method that
 * starts with reading the same state from `this`.
 */
private fun Method.readStateSmali(): String {
    val getValueIndex = indexOfFirst("state") {
        it.getReference<MethodReference>()?.run { name == "getValue" && hasSignature("Ljava/lang/Object;") } == true
    }
    val instructions = instructions
    val getValue = instructions[getValueIndex]
    val flow = instructions[getValueIndex - 2].getReference<FieldReference>()
    val state = instructions[getValueIndex - 1].getReference<FieldReference>()
    if (flow?.definingClass != definingClass || state?.definingClass != flow.type) {
        throw PatchException("$this does not read the state from a flow")
    }
    return """
        iget-object v0, v0, $flow
        iget-object v0, v0, $state
        ${getValue.opcode.name} { v0 }, ${getValue.getReference<MethodReference>()}
        move-result-object v0
    """
}
