package app.mapsvoice.patches

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.FormFactor
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import java.util.logging.Logger

// Google Maps Automotive speaks directions with Google's online voice and a text-to-speech engine on the device. For
// the device voice, Maps 26.10 names Google's TTS app (com.google.android.tts) in its TextToSpeech client and, right
// after the engine starts, checks that the engine which answered is that app: any other engine counts as failed and is
// never asked for a prompt. So on a head unit without Google's TTS app, the device voice stays silent.
//
// This patch lets the user pick the engine (the system default or any installed TTS app). It changes no code that
// fangkampanat's Google Maps Automotive patches change, so both bundles can patch Maps together:
// - Each const-string "com.google.android.tts" in Maps becomes VoiceEngine.mapsEnginePackage(): Maps' client binds the
//   chosen engine and the start-up check accepts it.
// - Maps' `new TextToSpeech(...)` becomes `new VoiceEngineTts(...)` with the same registers: a subclass that answers
//   Maps' language check with a language the engine has, and counts its prompts.
// - The manifest gets the "Maps voice" tile (choose the engine, Test voice, Status) and, for Android 11+, the query
//   that lets Maps see other TTS engines.
// When Maps uses its device voice (always, or where Google's online voice fails, as with the "Navigation speech"
// patch), the chosen engine speaks it.

private const val EXTENSION = "Lapp/mapsvoice/extension/"
private const val VOICE_ENGINE_CLASS = "${EXTENSION}VoiceEngine;"
private const val VOICE_ENGINE_TTS_CLASS = "${EXTENSION}VoiceEngineTts;"
private const val ACTIVITY_CLASS_NAME = "app.mapsvoice.extension.VoiceEngineActivity"
private const val TEXT_TO_SPEECH = "Landroid/speech/tts/TextToSpeech;"
private const val CONTEXT = "Landroid/content/Context;"
private const val INIT_LISTENER = "Landroid/speech/tts/TextToSpeech\$OnInitListener;"
private const val STRING = "Ljava/lang/String;"
private const val GOOGLE_TTS = "com.google.android.tts"
private const val TTS_SERVICE_ACTION = "android.intent.action.TTS_SERVICE"
private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
private val logger = Logger.getLogger("app.mapsvoice.patches.NavigationVoiceEnginePatch")

/** The two public TextToSpeech constructors; the hidden five-argument one is left alone. */
private val supportedConstructors = listOf(
    listOf(CONTEXT, INIT_LISTENER),
    listOf(CONTEXT, INIT_LISTENER, STRING),
)

// The same app as fangkampanat/google-maps-automotive-patches, so Morphe Manager offers both sources for it.
internal val COMPATIBILITY_MAPS_AUTOMOTIVE = Compatibility(
    name = "Google Maps Automotive",
    packageName = "com.google.android.apps.maps",
    apkFileType = ApkFileType.APK_REQUIRED,
    appIconColor = 0x4285F4,
    signatures = setOf(
        "1975b2f17177bc89a5dff31f9e64a6cae281a53dc1d1d59b1d147fe1c82afa00",
        "d22cc500299fb22873a01a010de1c82fbe4d061119b94814dd301dab50cb7678",
    ),
    targets = listOf(AppTarget(version = null, minSdk = 29)),
    formFactor = FormFactor.AUTOMOTIVE,
)

private val voiceEngineOption = stringOption(
    key = "voiceEngine",
    default = "system",
    values = mapOf(
        "System default (or the only installed engine)" to "system",
        "SherpaTTS" to "org.woheller69.ttsengine",
        "RHVoice" to "com.github.olga_yakovleva.rhvoice.android",
        "eSpeak NG" to "com.reecedunn.espeak",
        "Google Speech Services (no change)" to "maps",
    ),
    title = "Voice engine",
    description = "The text-to-speech app that speaks directions: \"system\" for Android's default engine (or the " +
        "first installed one where the head unit sets none), or the package name of any installed TTS app. " +
        "The \"Maps voice\" tile can change it later.",
    required = true,
) { it != null && (it == "system" || it == "maps" || PACKAGE_NAME.matches(it.trim())) }

@Suppress("unused")
val navigationVoiceEnginePatch = patch(
    name = "Navigation voice engine",
    description = "Speaks directions with the text-to-speech app you pick, such as SherpaTTS, instead of Google's TTS " +
        "app, which Maps otherwise requires. Adds a \"Maps voice\" tile to choose and test it.",
) {
    compatibleWith(COMPATIBILITY_MAPS_AUTOMOTIVE)
    extendWith("extensions/extension.mpe")
    voiceEngineOption()

    execute {
        val engine = voiceEngineOption.value!!.trim()

        resourceXml("AndroidManifest.xml").use { manifest ->
            val root = manifest.root
            // Android 11+ shows an app only the packages it declares; Maps declares Google's TTS app only.
            val queries = manifest.elements("queries").firstOrNull() ?: root.appendChild("queries")
            val declared = queries.elements("action").any { it.attribute("android:name") == TTS_SERVICE_ACTION }
            if (!declared) {
                queries.appendChild("intent") {
                    appendChild("action") { setAttribute("android:name", TTS_SERVICE_ACTION) }
                }
            }
            val packageName = root.attribute("package") ?: throw PatchException("The manifest has no package")
            val application = manifest.elements("application").firstOrNull()
                ?: throw PatchException("The manifest has no application")
            // No android:icon: the tile shows Maps' own icon.
            application.appendChild("activity") {
                setAttribute("android:name", ACTIVITY_CLASS_NAME)
                setAttribute("android:label", "Maps voice")
                setAttribute("android:exported", "true")
                setAttribute("android:taskAffinity", "$packageName.voiceengine")
                setAttribute("android:excludeFromRecents", "true")
                setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
                appendChild("intent-filter") {
                    appendChild("action") { setAttribute("android:name", "android.intent.action.MAIN") }
                    appendChild("category") { setAttribute("android:name", "android.intent.category.LAUNCHER") }
                }
            }
        }

        // The option becomes the body of VoiceEngine.patchedEngine(); its validator allows letters, digits, '_' and
        // '.' only, so the literal needs no escaping.
        mutableClassDefBy(VOICE_ENGINE_CLASS).methods.single {
            it.name == "patchedEngine" && it.parameterTypes.isEmpty() && AccessFlags.STATIC.isSet(it.accessFlags)
        }.addInstructions(
            0,
            """
                const-string v0, "$engine"
                return-object v0
            """,
        )

        val (clients, names) = redirectMapsVoice()
        logger.info("Navigation voice engine: option $engine; $clients TextToSpeech clients, $names Google TTS names")
    }
}

private fun Instruction.isGoogleTtsName() =
    (opcode == Opcode.CONST_STRING || opcode == Opcode.CONST_STRING_JUMBO) &&
        getReference<StringReference>()?.string == GOOGLE_TTS

private fun Instruction.isTextToSpeechInit() =
    (opcode == Opcode.INVOKE_DIRECT || opcode == Opcode.INVOKE_DIRECT_RANGE) &&
        getReference<MethodReference>()?.let { it.definingClass == TEXT_TO_SPEECH && it.name == "<init>" } == true

private fun Instruction.registerList(): List<Int>? = when (this) {
    is FiveRegisterInstruction -> listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount)
    is RegisterRangeInstruction -> (startRegister until startRegister + registerCount).toList()
    else -> null
}

private fun mutableMethodOf(classType: String, method: Method): MutableMethod =
    mutableClassDefBy(classType).methods.first {
        it.name == method.name && it.returnType == method.returnType &&
            it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

/**
 * One pass over Maps' code (outside the extensions of any bundle) for both changes; returns the clients and the names
 * changed.
 * - Each `new-instance vX, TextToSpeech` + `invoke-direct {vX, ...}, TextToSpeech-><init>(...)` becomes the
 *   extension's subclass with the same registers. The new-instance is the last write of vX before the call, as R8
 *   emits it; any other shape fails the patch rather than leave a client unchanged.
 * - Each `const-string vX, "com.google.android.tts"` becomes `invoke-static VoiceEngine.mapsEnginePackage()` +
 *   `move-result-object vX`, from the method's end so earlier indexes stay valid.
 */
private fun redirectMapsVoice(): Pair<Int, Int> {
    val targets = mutableListOf<Pair<String, Method>>()
    classDefForEach { classDef ->
        // Extension code of this and other bundles (Morphe's are under app/morphe/extension/) is left alone.
        if (classDef.type.startsWith(EXTENSION) || classDef.type.startsWith("Lapp/morphe/extension/")) {
            return@classDefForEach
        }
        classDef.methods.forEach { method ->
            if (method.implementation?.instructions?.any { it.isTextToSpeechInit() || it.isGoogleTtsName() } == true) {
                targets += classDef.type to method
            }
        }
    }

    var clients = 0
    var names = 0
    targets.forEach { (classType, target) ->
        val method = mutableMethodOf(classType, target)
        var code = method.implementation!!.instructions.toList()
        code.indices.filter { code[it].isTextToSpeechInit() }.forEach { index ->
            val instruction = code[index]
            val parameters = instruction.getReference<MethodReference>()!!.parameterTypes.map { it.toString() }
            if (parameters !in supportedConstructors) {
                throw PatchException("Unsupported TextToSpeech constructor $parameters in $target")
            }
            val registers = instruction.registerList()
                ?: throw PatchException("Unexpected TextToSpeech constructor call in $target at $index")
            val self = registers.first()
            val writer = (index - 1 downTo 0).firstOrNull { previous ->
                code[previous].opcode.setsRegister() && (code[previous] as? OneRegisterInstruction)?.registerA == self
            }
            // No writer: a super(...) call in a subclass's constructor, where `this` is a parameter. Left as it is.
            if (writer == null) return@forEach
            val created = code[writer]
            if (created.opcode != Opcode.NEW_INSTANCE || created.getReference<TypeReference>()?.type != TEXT_TO_SPEECH) {
                throw PatchException("TextToSpeech in $target at $index is not made by new-instance (${created.opcode})")
            }
            method.replaceInstruction(writer, "new-instance v$self, $VOICE_ENGINE_TTS_CLASS")
            val constructor = "$VOICE_ENGINE_TTS_CLASS-><init>(${parameters.joinToString("")})V"
            method.replaceInstruction(
                index,
                if (instruction.opcode == Opcode.INVOKE_DIRECT_RANGE) {
                    "invoke-direct/range { v${registers.first()} .. v${registers.last()} }, $constructor"
                } else {
                    "invoke-direct { ${registers.joinToString { "v$it" }} }, $constructor"
                },
            )
            clients++
        }
        code = method.implementation!!.instructions.toList()
        for (index in code.indices.reversed()) {
            if (!code[index].isGoogleTtsName()) continue
            val register = (code[index] as OneRegisterInstruction).registerA
            method.replaceInstruction(index, "invoke-static { }, $VOICE_ENGINE_CLASS->mapsEnginePackage()$STRING")
            method.addInstructions(index + 1, "move-result-object v$register")
            names++
        }
        logger.info("Maps' voice redirected in $target")
    }
    if (clients == 0) throw PatchException("Maps creates no TextToSpeech client")
    if (names == 0) throw PatchException("Maps names no Google TTS app")
    return clients to names
}
