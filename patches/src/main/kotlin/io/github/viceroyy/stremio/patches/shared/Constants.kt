package io.github.viceroyy.stremio.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

internal object Constants {
    const val EXTENSION_PACKAGE = "Lio/github/viceroyy/stremio/extension"

    val COMPATIBILITY_STREMIO = Compatibility(
        name = "Stremio",
        packageName = "com.stremio.one",
        apkFileType = ApkFileType.APK,
        appIconColor = 0x7B5BF5,
        // Certificate of the official releases, the same for both targets.
        signatures = setOf("7e6a979c968f771e3fbcf2c2e8718ce61e708d87caf91fc13e2d4c19a8022c6b"),
        targets = listOf(
            AppTarget(version = "2.8.0-beta.1"),
            AppTarget(version = "2.7.1"),
        )
    )
}
