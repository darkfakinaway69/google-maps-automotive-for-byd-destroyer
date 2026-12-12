package app.mapsvoice.patches.music

import app.mapsvoice.patches.files.useMicroGRe
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.returnEarly
import com.android.tools.smali.dexlib2.AccessFlags
import java.util.logging.Logger

// Spotify on a head unit without Google Play services: Spotify runs without them, but Google sign-in, Cast, push
// messages and the advertising ID don't work. This patch makes it use MicroG-RE (app.revanced.android.gms) instead,
// as Files by Google's MicroG-RE support does:
// - Play services' "available?" check (the library's static (Context, int) check) always answers "yes", and the
//   "make sure they are" check passes.
// - Every exact Play services name and link in the code, and the cloud messaging names in the manifest, get
//   MicroG-RE's names; the manifest tells MicroG-RE that the app is com.spotify.music with Spotify's signature, so
//   Google sign-in works with the re-signed (and, with Rename Spotify, renamed) app.

private const val SPOTIFY_PACKAGE = "com.spotify.music"

/** SHA-1 of the certificate Spotify is signed with, lowercase hex, as MicroG-RE expects it. */
private const val SPOTIFY_SIGNATURE_SHA1 = "d6a6dced4a85f24204bf9505ccc1fce114cadb32"
private val logger = Logger.getLogger("app.mapsvoice.patches.music.SpotifyMicroGPatch")

/** Play services' "are they available" check: static (Context, int) -> status code. */
internal object SpotifyPlayServicesAvailableFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "I",
    parameters = listOf("Landroid/content/Context;", "I"),
    filters = listOf(
        string(" requires Google Play services, but their signature is invalid."),
    ),
)

/** The "make sure Play services are available" check, which throws when they aren't. */
internal object SpotifyPlayServicesEnsureFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "V",
    filters = listOf(
        string("Google Play Services not available"),
    ),
)

@Suppress("unused")
val spotifyMicroGPatch = patch(
    name = "MicroG-RE support",
    description = "Lets Spotify use MicroG-RE (app.revanced.android.gms) instead of Google Play services, for " +
        "Google sign-in, Cast and push messages. MicroG-RE must be installed.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY)

    execute {
        SpotifyPlayServicesAvailableFingerprint.method.returnEarly(0)
        SpotifyPlayServicesEnsureFingerprint.method.returnEarly()
        val (names, links) = useMicroGRe(SPOTIFY_PACKAGE, SPOTIFY_SIGNATURE_SHA1)
        logger.info("MicroG-RE support (Spotify): $names names and $links links now point to MicroG-RE")
    }
}
