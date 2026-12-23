package io.github.viceroyy.stremio.patches.clone

import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import io.github.viceroyy.stremio.patches.shared.Constants.COMPATIBILITY_STREMIO

private const val ORIGINAL_PACKAGE = "com.stremio.one"
private const val SEPARATE_PACKAGE = "$ORIGINAL_PACKAGE.patches"
private const val SEPARATE_LABEL = "Stremio Patches"

/** Names that only one installed app can own, or that refer to one. */
private val packageAttributes = mapOf(
    "permission" to "android:name",
    "uses-permission" to "android:name",
    "provider" to "android:authorities",
)

@Suppress("unused")
val separateAppPatch = patch(
    name = "Install as a separate app",
    description = "Gives the app its own package name and label, so it installs beside the original Stremio.",
    default = false
) {
    compatibleWith(COMPATIBILITY_STREMIO)

    execute {
        resourceXml("AndroidManifest.xml").use { manifest ->
            for ((tag, attribute) in packageAttributes) {
                manifest.elements(tag).forEach { element ->
                    val name = element.attribute(attribute) ?: return@forEach
                    if (name.startsWith("$ORIGINAL_PACKAGE.")) {
                        element.setAttribute(attribute, SEPARATE_PACKAGE + name.removePrefix(ORIGINAL_PACKAGE))
                    }
                }
            }
            manifest.elements("application").single().setAttribute("android:label", SEPARATE_LABEL)
            manifest.root.setAttribute("package", SEPARATE_PACKAGE)
        }
    }
}
