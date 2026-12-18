package app.mapsvoice.patches.spotify

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

/**
 * Spotify for phones and tablets (com.spotify.music), as APKMirror's APKM, for the patches based on BYD Multi Patcher
 * (https://github.com/AR-D-R/BYD-Multi-Patcher). Patch it with Morphe's own "Clone app" (from Morphe's patch source)
 * to install it next to another Spotify, as BYD Multi Patcher does (com.spotify.musia).
 */
internal val COMPATIBILITY_SPOTIFY_PHONE = Compatibility(
    name = "Spotify",
    packageName = "com.spotify.music",
    apkFileType = ApkFileType.APKM,
    appIconColor = 0x1DB954,
    signatures = setOf("6505b181933344f93893d586e399b94616183f04349cb572a9e81a3335e28ffd"),
    targets = listOf(AppTarget(version = "9.2.14.22", minSdk = 24)),
)

internal const val EXTENSION = "extensions/extension.mpe"
