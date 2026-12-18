package app.mapsvoice.patches.spotify

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.string
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

// Song on the BYD instrument cluster, ported from BYD Multi Patcher's direct BYD instrument-cluster relay.
// - A content provider (ClusterStarter) starts ClusterRelay when Spotify's main process starts. The relay connects to
//   Spotify's own player (SpotifyMediaBrowserService) and sends the song, play / pause and progress to BYD's
//   BYDAutoInstrumentDevice.
// - Spotify's player lets in only the apps on its list, checked by signature; its caller check (user id, package),
//   which onGetRoot calls, first lets in Spotify itself (ClusterRelay.selfCaller). onGetRoot first renames Spotify
//   itself to com.spotify.music (ClusterRelay.callerName), the name on its list, which a cloned Spotify doesn't have.
// - The BYD instrument permissions, as BYD Multi Patcher declares them.

private const val RELAY = "Lapp/mapsvoice/extension/spotify/cluster/ClusterRelay;"
private const val STARTER = "app.mapsvoice.extension.spotify.cluster.ClusterStarter"
private val PERMISSIONS = listOf(
    "android.permission.BYDAUTO_INSTRUMENT_COMMON",
    "android.permission.BYDAUTO_INSTRUMENT_GET",
    "android.permission.BYDAUTO_INSTRUMENT_SET",
)

/** Spotify's onGetRoot (package, user id, hints): it ignores callers its check doesn't trust. */
internal object OnGetRootFingerprint : Fingerprint(
    filters = listOf(
        string("MBS: onGetRoot: IGNORING request from untrusted package %s"),
    ),
)

@Suppress("unused")
val instrumentClusterPatch = patch(
    name = "Song on the BYD instrument cluster",
    description = "Shows the song Spotify plays, play / pause and its progress on the BYD instrument cluster. " +
        "On or off in Spotify BYD Settings (on by default). From BYD Multi Patcher.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY_PHONE)
    extendWith(EXTENSION)

    execute {
        // The caller check: (user id, package) boolean of onGetRoot's class.
        val root = OnGetRootFingerprint.method
        fun isCheck(ref: MethodReference) = ref.definingClass == root.definingClass && ref.returnType == "Z" &&
            ref.parameterTypes.map(CharSequence::toString) == listOf("I", "Ljava/lang/String;")
        val check = root.instructions.firstNotNullOfOrNull { ins ->
            val ref = (ins as? ReferenceInstruction)?.reference as? MethodReference
            ref?.takeIf { ins.opcode == Opcode.INVOKE_VIRTUAL && isCheck(it) }
        } ?: throw PatchException("Song on the BYD instrument cluster: no caller check in Spotify's $root")
        // Spotify serves only the apps on its list, Spotify itself under its original name; a cloned Spotify has
        // another name, so the relay asks under Spotify's original name.
        root.addInstructions(
            0,
            """
                invoke-static { p1, p2 }, $RELAY->callerName(Ljava/lang/String;I)Ljava/lang/String;
                move-result-object p1
            """,
        )
        mutableClassDefBy(check.definingClass).methods.single { it.name == check.name && isCheck(it) }.apply {
            addInstructionsAtControlFlowLabel(
                0,
                """
                    invoke-static { p1 }, $RELAY->selfCaller(I)Z
                    move-result t0
                    if-eqz t0, :check
                    return t0
                """,
                ExternalLabel("check", getInstruction(0)),
            )
        }

        addToSpotifyBydSettings(RELAY)

        resourceXml("AndroidManifest.xml").use { manifest ->
            val top = manifest.root
            val packageName = top.attribute("package") ?: "com.spotify.music"
            for (permission in PERMISSIONS) {
                if (manifest.elements("uses-permission").none { it.attribute("android:name") == permission }) {
                    top.appendChild("uses-permission") { setAttribute("android:name", permission) }
                }
            }
            val application = manifest.elements("application").first()
            if (application.children("provider").none { it.attribute("android:name") == STARTER }) {
                application.appendChild("provider") {
                    setAttribute("android:name", STARTER)
                    setAttribute("android:authorities", "$packageName.mapsvoice.cluster")
                    setAttribute("android:exported", "false")
                }
            }
        }
    }
}
