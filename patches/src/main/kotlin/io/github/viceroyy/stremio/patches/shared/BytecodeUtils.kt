package io.github.viceroyy.stremio.patches.shared

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val OBJECT_TYPE = "Ljava/lang/Object;"

internal val Method.instructions: List<Instruction>
    get() = implementation?.instructions?.toList() ?: throw PatchException("No code: $this")

internal inline fun Method.indexOfFirst(description: String, startIndex: Int = 0, predicate: (Instruction) -> Boolean): Int {
    val instructions = instructions
    for (index in startIndex until instructions.size) if (predicate(instructions[index])) return index
    throw PatchException("$this has no $description")
}

internal fun MethodReference.hasSignature(returnType: String, vararg parameters: String?) =
    this.returnType == returnType && parameterTypes.size == parameters.size &&
        // Null stands for any type.
        parameters.withIndex().all { (index, type) -> type == null || parameterTypes[index].toString() == type }

/**
 * The field that a data class prints after a label in its `toString()`. The labels are the only
 * names of the fields that survive obfuscation.
 */
internal fun Method.fieldPrintedAfter(label: String, type: String): FieldReference {
    val labelIndex = indexOfFirst("label \"$label\"") { it.getReference<StringReference>()?.string == label }
    val fieldIndex = indexOfFirst("field after \"$label\"", labelIndex) { it.getReference<FieldReference>() != null }
    val field = instructions[fieldIndex].getReference<FieldReference>()!!
    if (field.type != type) throw PatchException("Expected $type after \"$label\" but found $field")
    return field
}

/** The first `p` register of a parameter of a static method. */
internal fun Method.parameterRegister(index: Int) =
    parameterTypes.take(index).sumOf { type -> (if (type.toString() == "J" || type.toString() == "D") 2 else 1).toInt() }

/** Fails if code between two indices replaces the value of a register. */
internal fun Method.requireUnchanged(register: Int, startIndex: Int, endIndex: Int) {
    for (index in startIndex until endIndex) {
        val instruction = instructions[index]
        if (!instruction.opcode.setsRegister()) continue
        val target = (instruction as OneRegisterInstruction).registerA
        if (target == register || (instruction.opcode.setsWideRegister() && target + 1 == register)) {
            throw PatchException("$this changes v$register at index $index")
        }
    }
}

/** Makes an extension class a function of the app by implementing its obfuscated interface. */
internal fun implementFunction(extensionClass: String, functionType: String, parameterCount: Int) {
    val function = mutableClassDefBy(functionType).functionMethod(parameterCount)
    val parameters = List(parameterCount) { OBJECT_TYPE }
    val registers = List(parameterCount + 1) { "p$it" }.joinToString()

    mutableClassDefBy(extensionClass).apply {
        interfaces.add(functionType)
        addMethod(
            name = function.name,
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
            returnType = OBJECT_TYPE,
            parameters = parameters,
            smali = """
                invoke-virtual { $registers }, $extensionClass->patch_call(${parameters.joinToString("")})$OBJECT_TYPE
                move-result-object v0
                return-object v0
            """
        )
    }
}

/** The only method of a Kotlin function interface. */
internal fun ClassDef.functionMethod(parameterCount: Int) = functionMethodOrNull(parameterCount)
    ?: throw PatchException("$type is not a function with $parameterCount parameters")

internal fun ClassDef.functionMethodOrNull(parameterCount: Int) = methods.singleOrNull {
    AccessFlags.ABSTRACT.isSet(it.accessFlags) && it.returnType == OBJECT_TYPE &&
        it.parameterTypes.size == parameterCount && it.parameterTypes.all { type -> type.toString() == OBJECT_TYPE }
}
