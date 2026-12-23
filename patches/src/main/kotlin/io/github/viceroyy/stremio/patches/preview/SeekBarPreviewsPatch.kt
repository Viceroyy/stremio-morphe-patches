package io.github.viceroyy.stremio.patches.preview

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patcher.util.returnEarly
import io.github.viceroyy.stremio.patches.player.playerHookPatch
import io.github.viceroyy.stremio.patches.settings.settingsPagePatch
import io.github.viceroyy.stremio.patches.shared.Constants.COMPATIBILITY_STREMIO
import io.github.viceroyy.stremio.patches.shared.Constants.EXTENSION_PACKAGE
import io.github.viceroyy.stremio.patches.shared.functionMethod
import io.github.viceroyy.stremio.patches.shared.implementFunction
import io.github.viceroyy.stremio.patches.shared.parameterRegister

private const val LISTENERS_CLASS = "$EXTENSION_PACKAGE/seekbar/SeekListeners"

@Suppress("unused")
val seekBarPreviewsPatch = patch(
    name = "Seek bar previews",
    description = "Shows a frame of the video, the segment and the time above the seek bar while scrubbing.",
    default = true
) {
    compatibleWith(COMPATIBILITY_STREMIO)

    dependsOn(playerHookPatch, settingsPagePatch)

    execute {
        SeekBarPreviewsFeatureFingerprint.method.returnEarly(true)

        val seekBar = SeekBarFingerprint.method

        /** Replaces a callback parameter with its wrapper. */
        fun wrap(parameterIndex: Int, parameterCount: Int, wrapperClass: String, wrapMethod: String) {
            val functionType = seekBar.parameterTypes[parameterIndex].toString()
            val functionInterface = "$EXTENSION_PACKAGE/bridge/ComposeFunction$parameterCount;"

            mutableClassDefBy(functionType).apply {
                addPatchInterface(functionInterface, "patch_call", functionMethod(parameterCount))
            }
            implementFunction(wrapperClass, functionType, parameterCount)

            val register = "p${seekBar.parameterRegister(parameterIndex)}"
            seekBar.addInstructions(
                0,
                """
                    invoke-static/range { $register .. $register }, $LISTENERS_CLASS;->$wrapMethod($functionInterface)Ljava/lang/Object;
                    move-result-object t0
                    check-cast t0, $functionType
                    move-object/from16 $register, t0
                """
            )
        }

        val composerIndex = seekBar.parameterTypes.size - 2
        wrap(composerIndex - 2, 1, "$LISTENERS_CLASS\$OnSeek;", "wrapOnSeek")
        wrap(composerIndex - 1, 0, "$LISTENERS_CLASS\$OnSeekFinished;", "wrapOnSeekFinished")
    }
}
