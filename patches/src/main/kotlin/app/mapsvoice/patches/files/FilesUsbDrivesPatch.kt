package app.mapsvoice.patches.files

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.util.logging.Logger

// Files by Google lists a USB drive only on Android 12 and newer. On older Android (BYD head units run Android 10)
// it still finds the drive, through the system's list of volumes, but the code that builds the storage list skips
// the lookup behind an "Android 12 or newer?" check. Worse, the SD card entry leaves out every drive that the same
// lookup calls USB, so a USB drive shows up nowhere.
//
// This patch removes that check (1.13298: qdt.a(), `qfj.c(31)` right before `qdx.a()`), so the drive appears under
// "USB storage" as on newer Android. Files asks for access to the drive the way it does for SD cards on Android 10
// (the system's folder-access screen).
//
// The places that then treat a file or link as being on the USB drive have the same "Android 12 or newer?" check
// (1.13298: qtz.bh, qdi.a, qdq.b, qds.b). They are plain checks with no Android 12 feature behind them, so they are
// removed too: every method that names the USB storage type (the enum constant "USB") or reads the USB drive's root.
// Left as they are: the lookup itself (its Android 12 branch uses an Android 11 call) and the access request (it has
// its own way for older Android).
//
// FilesUsb.report logs what the lookup found and every volume Android reports, for the "Patch log" patch.

private val usbLogger = Logger.getLogger("app.mapsvoice.patches.files.FilesUsbDrivesPatch")

/** The USB drive lookup: no parameters, returns an Optional, logs "Error in getting USB volume!". */
internal object UsbVolumeFingerprint : Fingerprint(
    parameters = listOf(),
    filters = listOf(
        string("Error in getting USB volume!"),
    ),
)

private fun MethodReference.sameAs(other: MethodReference) = definingClass == other.definingClass &&
    name == other.name && returnType == other.returnType &&
    parameterTypes.map(CharSequence::toString) == other.parameterTypes.map(CharSequence::toString)

private fun Method.callsMethod(target: MethodReference) = implementation?.instructions?.any { instruction ->
    val call = instruction.getReference<MethodReference>() ?: return@any false
    call.definingClass == target.definingClass && call.name == target.name &&
        call.returnType == target.returnType && call.parameterTypes.isEmpty()
} == true

private const val REPORT = "Lapp/mapsvoice/extension/FilesUsb;->report(Ljava/lang/Object;)V"

@Suppress("unused")
val filesUsbDrivesPatch = patch(
    name = "USB drives",
    description = "Shows USB drives in Files by Google on Android 10 and 11 (such as BYD head units), not only on " +
        "Android 12 and newer.",
) {
    compatibleWith(COMPATIBILITY_FILES)
    extendWith("extensions/extension.mpe")

    execute {
        val lookup = UsbVolumeFingerprint.method
        val callers = mutableListOf<Pair<String, Method>>()
        classDefForEach { classDef ->
            classDef.methods.filter { it.callsMethod(lookup) }.forEach { callers += classDef.type to it }
        }

        var opened = 0
        val versionChecks = mutableListOf<MethodReference>()
        for ((type, found) in callers) {
            val method = mutableClassDefBy(type).methods.first {
                it.name == found.name && it.returnType == found.returnType &&
                    it.parameterTypes.map(CharSequence::toString) == found.parameterTypes.map(CharSequence::toString)
            }
            val code = method.instructions.toList()
            val calls = code.indices.filter { i ->
                code[i].getReference<MethodReference>()?.let {
                    it.definingClass == lookup.definingClass && it.name == lookup.name && it.parameterTypes.isEmpty()
                } == true
            }
            for (call in calls) {
                // `const/16 vA, 31` / `invoke-virtual {.., vA}, check(int) -> boolean` / `move-result vB` /
                // `if-eqz vB, skip` a few instructions before the lookup.
                for (i in maxOf(2, call - 8) until call) {
                    val literal = code[i - 2] as? NarrowLiteralInstruction ?: continue
                    val check = code[i - 1].getReference<MethodReference>() ?: continue
                    if (literal.narrowLiteral != 31 || check.returnType != "Z" ||
                        check.parameterTypes.map(CharSequence::toString) != listOf("I") ||
                        code[i].opcode != Opcode.MOVE_RESULT
                    ) continue
                    val register = (code[i] as OneRegisterInstruction).registerA
                    method.replaceInstruction(i, "const/16 v$register, 0x1")
                    usbLogger.info("USB drives: Android 12 check removed in $method")
                    versionChecks += check
                    opened++
                }
            }
            // Report the lookup's result (from the last call up, so earlier indexes stay valid).
            for (call in calls.reversed()) {
                if (code.getOrNull(call + 1)?.opcode != Opcode.MOVE_RESULT_OBJECT) continue
                val result = (code[call + 1] as OneRegisterInstruction).registerA
                method.addInstruction(call + 2, "invoke-static { v$result }, $REPORT")
            }
        }
        if (opened == 0) throw PatchException("USB drives: no Android 12 check before the USB drive lookup $lookup")

        // The USB storage type: an enum constant set from the string "USB" (next to "SD_CARD" and "INTERNAL"). More
        // than one enum has these names; the right one is the one the storage roots holder uses (below).
        val usbTypes = mutableListOf<FieldReference>()
        classDefForEach { classDef ->
            val init = classDef.methods.firstOrNull { it.name == "<clinit>" } ?: return@classDefForEach
            val code = init.implementation?.instructions?.toList() ?: return@classDefForEach
            val strings = code.mapNotNull { it.getReference<StringReference>()?.string }
            if ("USB" !in strings || "SD_CARD" !in strings || "INTERNAL" !in strings) return@classDefForEach
            val at = code.indexOfFirst { it.getReference<StringReference>()?.string == "USB" }
            code.drop(at).firstOrNull { it.opcode == Opcode.SPUT_OBJECT }?.getReference<FieldReference>()?.let(usbTypes::add)
        }

        // The USB drive's root: the field a constructor sets from the USB type (the storage roots holder).
        var usbType: FieldReference? = null
        var usbRoot: FieldReference? = null
        classDefForEach { classDef ->
            if (usbRoot != null) return@classDefForEach
            for (init in classDef.methods.filter { it.name == "<init>" }) {
                val code = init.implementation?.instructions?.toList() ?: continue
                for (type in usbTypes) {
                    val at = code.indexOfFirst { it.opcode == Opcode.SGET_OBJECT && it.getReference<FieldReference>() == type }
                    if (at < 0) continue
                    val field = code.drop(at).take(6).firstOrNull { it.opcode == Opcode.IPUT_OBJECT }
                        ?.getReference<FieldReference>() ?: continue
                    usbType = type
                    usbRoot = field
                    break
                }
                if (usbRoot != null) break
            }
        }
        val usb = usbType ?: throw PatchException("USB drives: Files' USB storage type not found")
        val root = usbRoot ?: throw PatchException("USB drives: Files' USB drive root not found")
        usbLogger.info("USB drives: USB type $usb, USB root $root")

        // Every other method that names the USB type or reads the USB root: drop its Android 12 check.
        val users = mutableListOf<Pair<String, Method>>()
        classDefForEach { classDef ->
            classDef.methods.filter { method ->
                method != lookup && method.implementation?.instructions?.any {
                    val field = it.getReference<FieldReference>()
                    (it.opcode == Opcode.SGET_OBJECT && field == usb) || (it.opcode == Opcode.IGET_OBJECT && field == root)
                } == true && method.implementation!!.instructions.any { ins ->
                    ins.getReference<MethodReference>()?.let { ref -> versionChecks.any { it.sameAs(ref) } } == true
                }
            }.forEach { users += classDef.type to it }
        }
        var more = 0
        for ((type, found) in users) {
            val method = mutableClassDefBy(type).methods.first {
                it.name == found.name && it.returnType == found.returnType &&
                    it.parameterTypes.map(CharSequence::toString) == found.parameterTypes.map(CharSequence::toString)
            }
            val code = method.instructions.toList()
            for (i in 2 until code.size) {
                val literal = code[i - 2] as? NarrowLiteralInstruction ?: continue
                val check = code[i - 1].getReference<MethodReference>() ?: continue
                if (literal.narrowLiteral != 31 || versionChecks.none { it.sameAs(check) } ||
                    code[i].opcode != Opcode.MOVE_RESULT
                ) continue
                val register = (code[i] as OneRegisterInstruction).registerA
                method.replaceInstruction(i, "const/16 v$register, 0x1")
                usbLogger.info("USB drives: Android 12 check removed in $method")
                more++
            }
        }
        if (more == 0) throw PatchException("USB drives: no Android 12 check where Files handles USB drives")
    }
}
