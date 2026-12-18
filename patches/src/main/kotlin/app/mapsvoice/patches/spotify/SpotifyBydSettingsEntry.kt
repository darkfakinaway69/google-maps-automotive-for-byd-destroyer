package app.mapsvoice.patches.spotify

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction

// "Spotify BYD Settings": one screen for the settings of this bundle's Spotify patches, opened from its own icon in
// the head unit's app list (Spotify's own settings are built from Spotify's servers and can't take a row). Each patch
// with settings calls addToSpotifyBydSettings with the extension class that has its patched(): that turns patched()
// on, so the screen lists it, and the first one adds the screen (an activity of Spotify's) to the manifest.

private const val SETTINGS_ACTIVITY = "app.mapsvoice.extension.spotify.settings.SpotifyBydSettings"

internal fun addToSpotifyBydSettings(patchedClass: String) {
    turnOn(patchedClass)
    resourceXml("AndroidManifest.xml").use { manifest ->
        val application = manifest.elements("application").first()
        if (application.children("activity").any { it.attribute("android:name") == SETTINGS_ACTIVITY }) return@use
        val packageName = manifest.root.attribute("package") ?: "com.spotify.music"
        application.appendChild("activity") {
            setAttribute("android:name", SETTINGS_ACTIVITY)
            setAttribute("android:label", "Spotify BYD Settings")
            setAttribute("android:icon", "@mipmap/ic_launcher")
            setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
            setAttribute("android:exported", "true")
            // Its own task, so opening it doesn't bring up Spotify's screen, and it stays out of the recent apps.
            setAttribute("android:taskAffinity", "$packageName.mapsvoice.settings")
            setAttribute("android:excludeFromRecents", "true")
            setAttribute("android:launchMode", "singleTask")
            appendChild("intent-filter") {
                appendChild("action") { setAttribute("android:name", "android.intent.action.MAIN") }
                appendChild("category") { setAttribute("android:name", "android.intent.category.LAUNCHER") }
            }
        }
    }
}

/** Makes [type]'s patched() return true. */
private fun turnOn(type: String) {
    val method = mutableClassDefBy(type).methods.firstOrNull {
        it.name == "patched" && it.parameterTypes.isEmpty() && it.returnType == "Z"
    } ?: throw PatchException("$type has no patched()")
    val first = method.implementation!!.instructions.first()
    if (first.opcode == Opcode.CONST_4 && (first as NarrowLiteralInstruction).narrowLiteral == 1) return
    method.addInstructions(0, "const/4 v0, 0x1\nreturn v0")
}
