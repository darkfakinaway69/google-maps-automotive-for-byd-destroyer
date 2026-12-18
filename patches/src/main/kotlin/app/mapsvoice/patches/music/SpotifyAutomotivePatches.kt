package app.mapsvoice.patches.music

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.util.logging.Logger

// Spotify Automotive (com.spotify.music 5.x, made for Android Automotive OS) on BYD head units. The approach follows
// Spotify for Android Head Units (https://github.com/romanchukg-cloud/spotify-android-head-units, its "Sign-in
// stability", headunit-test.8), written again here as Morphe patches; none of its code is copied.
//
// Stable sign-in:
// - Spotify ties its saved login to the device ID, which it reads from Settings.Secure ANDROID_ID. Head unit firmware
//   that gives a new ANDROID_ID (after an update, a reset of the head unit's settings, or at every start) makes Spotify
//   reject the saved login ("InvalidCredentials") and sign out. Every Settings.Secure.getString call in Spotify's code
//   that reads "android_id" goes through StableSignIn.secureString instead, which keeps the first ANDROID_ID it saw.
// - Spotify signs out when its Android account (type com.spotify) is removed, whatever account it was. A Spotify
//   account left over from an earlier sign-in that gets removed no longer signs out the current one: StableSignIn
//   .ignoreRemoval lets Spotify sign out only when no Spotify account is left.
//
// Head unit launcher: Spotify Automotive has no app icon: Android Automotive's media centre opens it. A launcher icon
// opens Spotify's sign-in (QR code) while signed out, and Spotify's settings page (account, Jam, sign out) once signed
// in. It also marks the automotive feature as not required, so the app installs on head units that don't declare it.

private const val SIGN_IN_CLASS = "Lapp/mapsvoice/extension/spotify/StableSignIn;"
private const val LAUNCHER_ACTIVITY = "app.mapsvoice.extension.spotify.SpotifyLauncher"

/** Settings.Secure.getString(ContentResolver, String) String. */
private fun isSecureGetString(ref: MethodReference) =
    ref.definingClass == "Landroid/provider/Settings\$Secure;" && ref.name == "getString" &&
        ref.returnType == "Ljava/lang/String;" &&
        ref.parameterTypes.map(CharSequence::toString) ==
        listOf("Landroid/content/ContentResolver;", "Ljava/lang/String;")

private val logger = Logger.getLogger("app.mapsvoice.patches.music.SpotifyAutomotivePatches")

/** AccountRemovedBroadcastReceiver.onReceive: signs Spotify out when its Android account is removed. */
internal object SpotifyAccountRemovedFingerprint : Fingerprint(
    definingClass = "Lcom/spotify/automotive/accountmanagerv2/AccountRemovedBroadcastReceiver;",
    name = "onReceive",
    returnType = "V",
    parameters = listOf("Landroid/content/Context;", "Landroid/content/Intent;"),
)

@Suppress("unused")
val spotifyStableSignInPatch = patch(
    name = "Stable sign-in",
    description = "Keeps you signed in to Spotify Automotive on head units: Spotify keeps the device ID it signed in " +
        "with even if the head unit's changes, and removing an old Spotify account no longer signs out the current " +
        "one.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")

    execute {
        // The device ID: every Settings.Secure.getString in a Spotify class that names "android_id".
        var replaced = 0
        for (classDef in classDefByStrings("android_id")) {
            if (classDef.type.startsWith("Lapp/mapsvoice/")) continue   // the extension itself reads the real one
            val mutable = mutableClassDefBy(classDef)
            for (method in mutable.methods) {
                if (method.implementation == null) continue
                val code = method.instructions.toList()
                code.forEachIndexed { index, ins ->
                    val ref = (ins as? ReferenceInstruction)?.reference as? MethodReference ?: return@forEachIndexed
                    if (!isSecureGetString(ref)) return@forEachIndexed
                    val call = when (ins.opcode) {
                        Opcode.INVOKE_STATIC -> (ins as FiveRegisterInstruction).let {
                            "invoke-static { v${it.registerC}, v${it.registerD} }"
                        }
                        Opcode.INVOKE_STATIC_RANGE -> (ins as RegisterRangeInstruction).let {
                            "invoke-static/range { v${it.startRegister} .. v${it.startRegister + 1} }"
                        }
                        else -> return@forEachIndexed
                    }
                    method.replaceInstruction(
                        index,
                        "$call, $SIGN_IN_CLASS->secureString(Landroid/content/ContentResolver;Ljava/lang/String;)" +
                            "Ljava/lang/String;",
                    )
                    replaced++
                }
            }
        }
        if (replaced == 0) throw PatchException("Stable sign-in: Spotify reads no device ID (android_id).")
        logger.info("Stable sign-in: $replaced device ID reads keep the first ID")

        // Removal of an Android account that isn't the last Spotify account: ignored.
        SpotifyAccountRemovedFingerprint.method.apply {
            addInstructionsAtControlFlowLabel(
                0,
                """
                    invoke-static { p1, p2 }, $SIGN_IN_CLASS->ignoreRemoval(Landroid/content/Context;Landroid/content/Intent;)Z
                    move-result t0
                    if-eqz t0, :receive
                    return-void
                """,
                ExternalLabel("receive", getInstruction(0)),
            )
        }
    }
}

@Suppress("unused")
val spotifyHeadUnitLauncherPatch = patch(
    name = "Head unit launcher",
    description = "Adds a Spotify icon to the head unit's app list (Spotify Automotive has none outside Android " +
        "Automotive). It opens the sign-in with a QR code while signed out, and Spotify's settings once signed in.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")

    execute {
        resourceXml("AndroidManifest.xml").use { manifest ->
            // Installs and runs without android.hardware.type.automotive (BYD DiLink and other head units).
            manifest.elements("uses-feature")
                .filter { it.attribute("android:name") == "android.hardware.type.automotive" }
                .forEach { it.setAttribute("android:required", "false") }

            val application = manifest.elements("application").first()
            if (application.children("activity").none { it.attribute("android:name") == LAUNCHER_ACTIVITY }) {
                application.appendChild("activity") {
                    setAttribute("android:name", LAUNCHER_ACTIVITY)
                    setAttribute("android:label", "@string/app_name")
                    setAttribute("android:icon", "@mipmap/ic_launcher")
                    setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
                    setAttribute("android:exported", "true")
                    setAttribute("android:excludeFromRecents", "true")
                    setAttribute("android:noHistory", "true")
                    appendChild("intent-filter") {
                        appendChild("action") { setAttribute("android:name", "android.intent.action.MAIN") }
                        appendChild("category") { setAttribute("android:name", "android.intent.category.LAUNCHER") }
                    }
                }
            }
        }
    }
}
