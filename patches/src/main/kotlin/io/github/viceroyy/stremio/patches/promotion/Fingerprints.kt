package io.github.viceroyy.stremio.patches.promotion

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.literal

/** Shows the popup of the current event, such as the seasonal addons. The literal is its Compose key. */
internal object EventPopupFingerprint : PopupFingerprint(270663823)

/** Shows the campaigns of the remote configuration, such as discounts. The literal is its Compose key. */
internal object CampaignPopupFingerprint : PopupFingerprint(984187195)

/** A popup without any state from its caller: its parameters are the change flags and the composer. */
internal abstract class PopupFingerprint(key: Long) : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("I", "L"),
    filters = listOf(literal(key))
)
