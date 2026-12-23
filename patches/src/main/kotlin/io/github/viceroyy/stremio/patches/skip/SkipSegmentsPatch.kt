package io.github.viceroyy.stremio.patches.skip

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import io.github.viceroyy.stremio.patches.player.playerHookPatch
import io.github.viceroyy.stremio.patches.settings.settingsPagePatch
import io.github.viceroyy.stremio.patches.shared.Constants.COMPATIBILITY_STREMIO
import io.github.viceroyy.stremio.patches.shared.Constants.EXTENSION_PACKAGE
import io.github.viceroyy.stremio.patches.shared.hasSignature
import io.github.viceroyy.stremio.patches.shared.indexOfFirst
import io.github.viceroyy.stremio.patches.shared.requireUnchanged

private const val MARKS_CLASS = "$EXTENSION_PACKAGE/seekbar/SeekBarMarks;"
private const val COMPOSER_INTERFACE = "$EXTENSION_PACKAGE/bridge/ComposeComposer;"

@Suppress("unused")
val skipSegmentsPatch = patch(
    name = "Skip segments",
    description = "Skips intros, recaps, credits and more using IntroDB and Anime-Skip, and marks them on the seek bar.",
    default = true
) {
    compatibleWith(COMPATIBILITY_STREMIO)

    dependsOn(playerHookPatch, settingsPagePatch)

    execute {
        SkipSegmentsFeatureFingerprint.method.returnEarly(true)

        val segment = SeekBarSegmentFingerprint.method
        val content = SeekBarContentFingerprint.method
        val composerType = segment.parameterTypes[2].toString()

        // The composable that both methods draw a colored box with.
        fun MethodReference.isBox() = hasSignature("V", null, composerType, "I")
        val segmentBox = segment.indexOfFirst("box") { it.getReference<MethodReference>()?.isBox() == true }
            .let { segment.getInstruction(it).getReference<MethodReference>()!! }

        // The first box is the track. Marks go right above it, below the progress and the thumb.
        val trackIndex = content.indexOfFirst("track") { it.getReference<MethodReference>() == segmentBox }
        val composerRegister = content.getInstruction<FiveRegisterInstruction>(trackIndex).registerD
        val widthIndex = content.indexOfFirst("track width") { it.opcode == Opcode.INT_TO_FLOAT }
        val widthRegister = content.getInstruction<OneRegisterInstruction>(widthIndex).registerA
        content.requireUnchanged(widthRegister, widthIndex + 1, trackIndex)

        fun composerCall(parameter: String) = content.indexOfFirst("composer call", trackIndex) {
            it.getReference<MethodReference>()?.run {
                definingClass == composerType && hasSignature("V", parameter)
            } == true
        }.let { content.getInstruction(it).getReference<MethodReference>()!! }

        val startReplaceGroup = composerCall("I")
        val endGroup = composerCall("Z")
        mutableClassDefBy(composerType).apply {
            addPatchInterface(COMPOSER_INTERFACE, "patch_startReplaceGroup", startReplaceGroup)
            addPatchInterface(
                COMPOSER_INTERFACE,
                "patch_endReplaceGroup",
                """
                    const/4 v0, 0x0
                    invoke-virtual { p0, v0 }, $endGroup
                    return-void
                """
            )
            addPatchInterface(
                COMPOSER_INTERFACE,
                "patch_seekBarSegment",
                """
                    const/4 v0, 0x0
                    invoke-static { p1, p2, p0, v0 }, $segment
                    return-void
                """
            )
        }

        content.addInstructions(
            trackIndex + 1,
            "invoke-static { v$widthRegister, v$composerRegister }, $MARKS_CLASS->compose(F$COMPOSER_INTERFACE)V"
        )

        // The color, after its transparency was applied.
        val colorIndex = segment.indexOfFirst("color") { it.getReference<MethodReference>()?.hasSignature("J", "J", "F") == true } + 1
        val colorRegister = segment.getInstruction<OneRegisterInstruction>(colorIndex).registerA
        val startRegister = segment.implementation!!.registerCount - 4
        segment.requireUnchanged(startRegister, 0, colorIndex)
        segment.requireUnchanged(startRegister + 1, 0, colorIndex)
        segment.addInstructions(
            colorIndex + 1,
            """
                invoke-static { p0, p1, v$colorRegister, v${colorRegister + 1} }, $MARKS_CLASS->color(FFJ)J
                move-result-wide v$colorRegister
            """
        )
    }
}
