package app.mapsvoice.patches.files

import app.morphe.patcher.Fingerprint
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
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.util.logging.Logger

// Files by Google lists a USB drive only on Android 12 and newer. On older Android (BYD head units run Android 10)
// it still finds the drive, through the system's list of volumes, but the code that builds the storage list skips
// the lookup behind an "Android 12 or newer?" check. Worse, the SD card entry leaves out every drive that the same
// lookup calls USB, so a USB drive shows up nowhere.
//
// This patch removes that check (1.13298: qdt.a(), `qfj.c(31)` right before `qdx.a()`), so the drive appears under
// "USB storage" as on newer Android. Files asks for access to the drive the way it does for SD cards on Android 10
// (the system's folder-access screen). The SD card and other checks stay as they are.

private val usbLogger = Logger.getLogger("app.mapsvoice.patches.files.FilesUsbDrivesPatch")

/** The USB drive lookup: no parameters, returns an Optional, logs "Error in getting USB volume!". */
internal object UsbVolumeFingerprint : Fingerprint(
    parameters = listOf(),
    filters = listOf(
        string("Error in getting USB volume!"),
    ),
)

private fun Method.callsMethod(target: MethodReference) = implementation?.instructions?.any { instruction ->
    val call = instruction.getReference<MethodReference>() ?: return@any false
    call.definingClass == target.definingClass && call.name == target.name &&
        call.returnType == target.returnType && call.parameterTypes.isEmpty()
} == true

@Suppress("unused")
val filesUsbDrivesPatch = patch(
    name = "USB drives",
    description = "Shows USB drives in Files by Google on Android 10 and 11 (such as BYD head units), not only on " +
        "Android 12 and newer.",
) {
    compatibleWith(COMPATIBILITY_FILES)

    execute {
        val lookup = UsbVolumeFingerprint.method
        val callers = mutableListOf<Pair<String, Method>>()
        classDefForEach { classDef ->
            classDef.methods.filter { it.callsMethod(lookup) }.forEach { callers += classDef.type to it }
        }

        var opened = 0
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
                    opened++
                }
            }
        }
        if (opened == 0) throw PatchException("USB drives: no Android 12 check before the USB drive lookup $lookup")
    }
}
