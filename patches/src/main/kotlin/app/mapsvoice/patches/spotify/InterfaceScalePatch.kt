package app.mapsvoice.patches.spotify

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.intOption
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import java.util.logging.Logger

// Interface scale, like BYD Multi Patcher's (100-150 %, 115 % by default). Instead of rewriting every size in
// Spotify's resources, Spotify gets its own display density (dpi): the system's times the scale, for Spotify only, so
// both its classic screens and its Compose screens grow. Spotify's Application and its launcher activity: walking up
// from each, the first class of Spotify's code with attachBaseContext(Context) first passes its context through
// DisplayScale (wrap / wrapActivity). For the activities that is AppCompatActivity, shared by Spotify's activities.

private const val DISPLAY_SCALE = "Lapp/mapsvoice/extension/spotify/display/DisplayScale;"
private val logger = Logger.getLogger("app.mapsvoice.patches.spotify.InterfaceScalePatch")

private val scaleOption = intOption(
    key = "scale",
    default = 115,
    values = mapOf(
        "100 % (Spotify's own)" to 100,
        "110 %" to 110,
        "115 % (default)" to 115,
        "125 %" to 125,
        "135 %" to 135,
        "150 %" to 150,
    ),
    title = "Scale",
    description = "Spotify's interface size, in percent of the head unit's. 100 to 150.",
    required = true,
) { it != null && it in 100..150 }

@Suppress("unused")
val interfaceScalePatch = patch(
    name = "Interface scale",
    description = "Makes Spotify's text, buttons and covers larger on the head unit (115 % by default), for Spotify " +
        "only. Its large-screen layout stays.",
) {
    compatibleWith(COMPATIBILITY_SPOTIFY_PHONE)
    extendWith(EXTENSION)
    scaleOption()

    execute {
        val percent = scaleOption.value!!
        mutableClassDefBy(DISPLAY_SCALE).methods.single { it.name == "scalePercent" }
            .addInstructions(0, "const/16 v0, $percent\nreturn v0")

        var application: String? = null
        var launcher: String? = null
        resourceXml("AndroidManifest.xml").use { manifest ->
            val app = manifest.elements("application").first()
            val pkg = manifest.root.attribute("package") ?: ""
            fun full(name: String?) = name?.let { if (it.startsWith(".")) pkg + it else it }
            fun isLauncher(element: app.morphe.patcher.xml.XmlElement) = element.children("intent-filter").any { filter ->
                filter.children("action").any { it.attribute("android:name") == "android.intent.action.MAIN" } &&
                    filter.children("category").any { it.attribute("android:name") == "android.intent.category.LAUNCHER" }
            }
            application = full(app.attribute("android:name"))
            launcher = full(app.children("activity").firstOrNull(::isLauncher)?.attribute("android:name"))
                ?: full(app.children("activity-alias").firstOrNull(::isLauncher)?.attribute("android:targetActivity"))
        }

        listOf(application to "wrap", launcher to "wrapActivity").forEach { (name, entry) ->
            name ?: throw PatchException("Interface scale: Spotify's manifest has no " +
                if (entry == "wrap") "Application" else "launcher activity")
            var type: String? = "L" + name.replace('.', '/') + ";"
            while (type != null) {
                val def = classDefByOrNull(type) ?: break
                val found = def.methods.any {
                    it.name == "attachBaseContext" && it.returnType == "V" && it.implementation != null &&
                        it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/content/Context;")
                }
                if (found) {
                    mutableClassDefBy(type).methods.single {
                        it.name == "attachBaseContext" && it.returnType == "V" &&
                            it.parameterTypes.map(CharSequence::toString) == listOf("Landroid/content/Context;")
                    }.addInstructions(
                        0,
                        """
                            invoke-static { p1 }, $DISPLAY_SCALE->$entry(Landroid/content/Context;)Landroid/content/Context;
                            move-result-object p1
                        """,
                    )
                    logger.info("Interface scale $percent %: $entry in $type->attachBaseContext (from $name)")
                    return@forEach
                }
                type = def.superclass
            }
            throw PatchException("Interface scale: no attachBaseContext in Spotify's code above $name")
        }
    }
}
