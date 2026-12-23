package io.github.viceroyy.stremio.patches.promotion

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import io.github.viceroyy.stremio.patches.shared.Constants.COMPATIBILITY_STREMIO

@Suppress("unused")
val disablePromotionsPatch = patch(
    name = "Disable promotions",
    description = "Hides the popups that Stremio's servers send, such as seasonal addons, discounts and announcements."
) {
    compatibleWith(COMPATIBILITY_STREMIO)

    execute {
        // Popups that are never composed do not ask the server for their content either.
        listOf(EventPopupFingerprint, CampaignPopupFingerprint).forEach {
            it.method.addInstructions(0, "return-void")
        }
    }
}
