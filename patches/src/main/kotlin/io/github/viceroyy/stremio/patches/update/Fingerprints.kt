package io.github.viceroyy.stremio.patches.update

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.string

/** Whether the app updates itself, which it does unless a store installed it. */
internal object UpdatesItselfFingerprint : Fingerprint(
    isStatic = true,
    returnType = "Z",
    parameters = listOf("Landroid/content/Context;"),
    filters = listOf(string("android.permission.REQUEST_INSTALL_PACKAGES"))
)
