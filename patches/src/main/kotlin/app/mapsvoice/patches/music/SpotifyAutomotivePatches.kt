package app.mapsvoice.patches.music

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByStrings
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.stringOption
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
// Head unit launcher: Spotify Automotive has no app icon: Android Automotive's media centre opens it. Like a media
// centre, the launcher icon first connects to Spotify's player (which starts Spotify's core; the sign-in screen alone
// keeps loading), then opens the sign-in the player asks for (QR code) while signed out, and Spotify's settings page
// (account, Jam, sign out) once signed in. Spotify's caller check lets Spotify's own user id in for this. It also marks the automotive feature as not required, so the app installs on head units that don't declare it.

private const val SIGN_IN_CLASS = "Lapp/mapsvoice/extension/spotify/StableSignIn;"
private const val LAUNCHER_ACTIVITY = "app.mapsvoice.extension.spotify.SpotifyLauncher"
private const val LAUNCHER_CLASS = "Lapp/mapsvoice/extension/spotify/SpotifyLauncher;"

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
        // The launcher connects to Spotify's own player (as a media centre does, which starts Spotify's core), but
        // Spotify's allowlist checks its original signature: let Spotify itself (its own user id) in.
        val root = spotifyAutomotiveOnGetRoot
            ?: throw PatchException("Head unit launcher: no Spotify Automotive player service (onGetRoot)")
        spotifyAutomotiveCallerCheck(root, "Head unit launcher").apply {
            addInstructionsAtControlFlowLabel(
                0,
                """
                    invoke-static { p2 }, $LAUNCHER_CLASS->selfCaller(I)Z
                    move-result t0
                    if-eqz t0, :check
                    return t0
                """,
                ExternalLabel("check", getInstruction(0)),
            )
        }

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

// Package name: a head unit can't install Spotify Automotive next to another com.spotify.music (such as an old
// Spotify that came with the car), as the signature differs. Renamed, it installs next to it. Android keeps per app:
// its package, its own permissions and its content provider names, so those are renamed with it; Spotify's Android
// account type (com.spotify) too, so its sign-in can't clash with another Spotify's accounts.

private const val SPOTIFY_PACKAGE = "com.spotify.music"
private const val HEAD_UNIT_PACKAGE = "com.spotify.headunit"
private val PACKAGE_NAME_REGEX = Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")

private val spotifyPackageNameOption = stringOption(
    key = "packageName",
    default = HEAD_UNIT_PACKAGE,
    values = mapOf(
        "$HEAD_UNIT_PACKAGE (renamed, default)" to HEAD_UNIT_PACKAGE,
        "$SPOTIFY_PACKAGE (original)" to SPOTIFY_PACKAGE,
    ),
    title = "Package name",
    description = "Renamed ($HEAD_UNIT_PACKAGE, the default): installs next to another Spotify, such as the one that " +
        "came with the car. Original ($SPOTIFY_PACKAGE): only if no other $SPOTIFY_PACKAGE is installed. Keep the " +
        "name starting with com.spotify. so Maps' Live card finds it.",
    required = true,
) { it != null && PACKAGE_NAME_REGEX.matches(it.trim()) }

@Suppress("unused")
val spotifyPackageNamePatch = patch(
    name = "Package name",
    description = "Renames Spotify Automotive ($HEAD_UNIT_PACKAGE by default), so it installs next to another " +
        "Spotify on the head unit, such as the one that came with the car.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")
    spotifyPackageNameOption()

    execute {
        val target = spotifyPackageNameOption.value!!.trim()
        if (target == SPOTIFY_PACKAGE) return@execute

        // Values first, while the resource table and the manifest still have the same package name.
        resourceXml("res/values/strings.xml").use { strings ->
            strings.resource("account_type").text = target
            strings.resource("media_provider_authority").text = "$target.mediaapi"
        }
        // Stable sign-in and Head unit launcher look for accounts of the new type.
        mutableClassDefBy(SIGN_IN_CLASS).methods.single { it.name == "accountType" }
            .addInstructions(0, "const-string v0, \"$target\"\nreturn-object v0")
    }

    // The manifest last, after the other patches (Head unit launcher, Live card, Assistant autoplay) edited it.
    finalize {
        val target = spotifyPackageNameOption.value!!.trim()
        if (target == SPOTIFY_PACKAGE) return@finalize
        resourceXml("AndroidManifest.xml").use { manifest ->
            val root = manifest.root
            val packageName = root.attribute("package")
            if (packageName != SPOTIFY_PACKAGE) {
                throw PatchException("Package name: expected $SPOTIFY_PACKAGE, found $packageName")
            }
            root.setAttribute("package", target)
            listOf("android:sharedUserId", "android:sharedUserLabel").forEach {
                if (root.hasAttribute(it)) root.removeAttribute(it)
            }

            fun rename(value: String) =
                if (value == SPOTIFY_PACKAGE || value.startsWith("$SPOTIFY_PACKAGE.") || value.startsWith("$SPOTIFY_PACKAGE:")) {
                    target + value.removePrefix(SPOTIFY_PACKAGE)
                } else {
                    value
                }

            val all = mutableListOf<app.morphe.patcher.xml.XmlElement>()
            fun collect(element: app.morphe.patcher.xml.XmlElement) {
                all += element
                element.children.forEach(::collect)
            }
            collect(root)

            // Spotify's own permissions (androidx builds DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION from the package).
            val own = all.filter { it.tag == "permission" }.mapNotNull { it.attribute("android:name") }
                .filter { it.startsWith("$SPOTIFY_PACKAGE.") }.toSet()
            var renamed = 0
            for (element in all) {
                for (attribute in element.attributeNames.toList()) {
                    val value = element.attribute(attribute) ?: continue
                    val new = when {
                        // @string/media_provider_authority is renamed above.
                        attribute == "android:authorities" && !value.startsWith("@") ->
                            value.split(';').joinToString(";", transform = ::rename)
                        attribute == "android:process" || attribute == "android:taskAffinity" -> rename(value)
                        attribute == "android:name" && element.tag in setOf("permission", "uses-permission") &&
                            value in own -> rename(value)
                        attribute in setOf("android:permission", "android:readPermission", "android:writePermission") &&
                            value in own -> rename(value)
                        else -> value
                    }
                    if (new != value) {
                        element.setAttribute(attribute, new)
                        renamed++
                    }
                }
            }
            logger.info("Package name: $target, $renamed names in the manifest")
        }
    }
}
