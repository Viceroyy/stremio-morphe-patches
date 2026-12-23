package io.github.viceroyy.stremio.patches.settings

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import io.github.viceroyy.stremio.patches.player.playerHookPatch
import io.github.viceroyy.stremio.patches.shared.Constants.EXTENSION_PACKAGE
import io.github.viceroyy.stremio.patches.shared.OBJECT_TYPE
import io.github.viceroyy.stremio.patches.shared.functionMethodOrNull
import io.github.viceroyy.stremio.patches.shared.hasSignature
import io.github.viceroyy.stremio.patches.shared.implementFunction
import io.github.viceroyy.stremio.patches.shared.indexOfFirst
import io.github.viceroyy.stremio.patches.shared.instructions
import io.github.viceroyy.stremio.patches.shared.requireUnchanged

private const val COMPOSE_CLASS = "$EXTENSION_PACKAGE/bridge/Compose;"
private const val PAGE_CLASS = "$EXTENSION_PACKAGE/ui/SettingsPage"
private const val SECTION_CLASS = "$EXTENSION_PACKAGE/ui/SettingsSection;"

private const val ICON = "filters"

/**
 * Adds the settings of the other patches to the app's own settings, composed with the app's own
 * components. Version 2.8.0 lists its sections and opens a page for each, so the settings get an entry
 * and a page. Version 2.7.1 has all sections on one page, so they get a section there.
 */
internal val settingsPagePatch = patch {
    dependsOn(playerHookPatch)

    execute {
        val hasSectionPages = SectionsFingerprint.methodOrNull != null
        val section = if (hasSectionPages) PageColumnFingerprint.method else TitledSectionFingerprint.method

        implementComponents(section, hasSectionPages)
        if (hasSectionPages) {
            addSection()
            addSectionPage()
        } else {
            addToSinglePage()
        }
    }
}

/** Connects the methods of the extension's `Compose` class with the app's composables. */
private fun implementComponents(section: Method, hasSectionPages: Boolean) {
    val toggle = ToggleCallFingerprint.let {
        it.method.getInstruction(it.instructionMatches.last().index).getReference<MethodReference>()!!
    }
    val textInput = TextInputFingerprint.method
    val listenerType = toggle.parameterTypes[2].toString()
    val composerType = toggle.parameterTypes[3].toString()
    if (textInput.parameterTypes[3].toString() != listenerType || textInput.parameterTypes[4].toString() != composerType) {
        throw PatchException("$textInput and $toggle have different listeners or composers")
    }

    // The text input remembers whether its dialog is open in a state.
    val stateOf = textInput.indexOfFirst("state") {
        it.opcode == Opcode.INVOKE_STATIC && it.getReference<MethodReference>()?.run {
            returnType.startsWith("L") && hasSignature(returnType, OBJECT_TYPE)
        } == true
    }.let { textInput.getInstruction(it).getReference<MethodReference>()!! }
    val stateType = stateOf.returnType

    val composableType = section.composableType()
    val composableClass = classDefBy(composableType)
    // The key, whether it is tracked, and the function, in an order that depends on the version.
    val constructor = composableClass.methods.single { it.name == "<init>" && it.parameterTypes.size == 3 }
    val constructorTypes = constructor.parameterTypes.map { it.toString() }
    val functionType = constructorTypes.single { it != "I" && it != "Z" }

    fun function(parameterCount: Int) = composableClass.interfaces.singleOrNull {
        classDefByOrNull(it)?.functionMethodOrNull(parameterCount) != null
    } ?: throw PatchException("$composableType is not a function with $parameterCount parameters")

    implementFunction("$PAGE_CLASS\$Toggle;", listenerType, parameterCount = 1)
    implementFunction("$PAGE_CLASS\$ClientIdInput;", listenerType, parameterCount = 1)
    implementFunction("$PAGE_CLASS\$Rows;", function(2), parameterCount = 2)
    implementFunction("$PAGE_CLASS\$Item;", function(3), parameterCount = 3)

    implement(
        "stateOf",
        """
            invoke-static { p0 }, $stateOf
            move-result-object v0
            return-object v0
        """
    )
    implement(
        "get",
        """
            check-cast p0, $stateType
            invoke-virtual { p0 }, $stateType->getValue()$OBJECT_TYPE
            move-result-object v0
            return-object v0
        """
    )
    implement(
        "set",
        """
            check-cast p0, $stateType
            invoke-virtual { p0, p1 }, $stateType->setValue($OBJECT_TYPE)V
            return-void
        """
    )
    implement(
        "composable",
        """
            new-instance v0, $composableType
            check-cast p1, $functionType
            const/4 v1, 0x0
            invoke-direct { v0, ${
                constructorTypes.joinToString { if (it == "I") "p0" else if (it == "Z") "v1" else "p1" }
            } }, $constructor
            return-object v0
        """
    )
    implement(
        "section",
        if (hasSectionPages) {
            // The defaults for the modifier and the padding.
            """
                const/4 v0, 0x0
                const/4 v1, 0x0
                move-object v2, p1
                check-cast v2, $composableType
                move-object v3, p2
                check-cast v3, $composerType
                const/16 v4, 0x180
                const/4 v5, 0x3
                invoke-static/range { v0 .. v5 }, $section
                return-void
            """
        } else {
            // The default for the divider below.
            """
                move-object v0, p0
                const v1, ${resourceId(ResourceType.DRAWABLE, ICON)}
                const/4 v2, 0x0
                move-object v3, p1
                check-cast v3, $composableType
                move-object v4, p2
                check-cast v4, $composerType
                const/16 v5, 0xc00
                const/4 v6, 0x4
                invoke-static/range { v0 .. v6 }, $section
                return-void
            """
        }
    )
    implement(
        "toggle",
        """
            check-cast p2, $listenerType
            check-cast p3, $composerType
            const/4 v0, 0x0
            invoke-static { p0, p1, p2, p3, v0 }, $toggle
            return-void
        """
    )
    implement(
        "textInput",
        """
            move-object v0, p0
            move-object v1, p1
            check-cast v1, ${textInput.parameterTypes[1]}
            move-object v2, p0
            move-object v3, p2
            check-cast v3, $listenerType
            move-object v4, p3
            check-cast v4, $composerType
            const/4 v5, 0x0
            invoke-static/range { v0 .. v5 }, $textInput
            return-void
        """
    )
    implement(
        "divider",
        if (hasSectionPages) {
            """
                check-cast p0, $composerType
                const/4 v0, 0x0
                invoke-static { v0, p0 }, ${DividerFingerprint.method}
                return-void
            """
        } else {
            "return-void"
        }
    )
}

/** Replaces the body of a method of the extension's `Compose` class. */
private fun implement(name: String, smali: String) {
    mutableClassDefBy(COMPOSE_CLASS).apply {
        val stub = methods.single { it.name == name }
        methods.remove(stub)
        addMethod(
            name = name,
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            returnType = stub.returnType,
            parameters = stub.parameterTypes.map { it.toString() },
            smali = smali
        )
    }
}

/** The type of a composable's content, a `ComposableLambdaImpl`. The composer follows it. */
private fun Method.composableType() = parameterTypes[parameterTypes.size - 4].toString()

// region 2.8.0

private fun addSection() {
    val sectionType = SectionsFingerprint.classDef.type

    SectionsFingerprint.let {
        val method = it.method
        // One constructor call for each section, and its number is the ordinal.
        val constructor = method.instructions.first { instruction -> instruction.opcode == Opcode.INVOKE_DIRECT }
            .getReference<MethodReference>()!!
        if (!constructor.hasSignature("V", "Ljava/lang/String;", "I")) throw PatchException("Unexpected constructor: $constructor")
        val count = method.instructions.count { instruction -> instruction.getReference<MethodReference>() == constructor }

        val (valuesIndex, sortedIndex) = it.instructionMatches.takeLast(2).map { match -> match.index }
        val register = method.getInstruction<OneRegisterInstruction>(valuesIndex).registerA
        // The entries of the enum, which the list is made from, are initialized last and only then.
        method.addInstructions(
            sortedIndex,
            """
                invoke-static { v$register }, $SECTION_CLASS->sort([Ljava/lang/Enum;)[Ljava/lang/Enum;
                move-result-object v$register
                check-cast v$register, [$sectionType
            """
        )
        method.addInstructions(
            valuesIndex,
            """
                new-instance t0, $sectionType
                const-string t1, "Patches"
                const/16 t2, $count
                invoke-direct { t0, t1, t2 }, $constructor
                invoke-static { v$register, t0 }, $SECTION_CLASS->add([Ljava/lang/Enum;Ljava/lang/Enum;)[Ljava/lang/Enum;
                move-result-object v$register
                check-cast v$register, [$sectionType
            """
        )
    }

    SectionTitleFingerprint.method.addInstructions(
        0,
        """
            invoke-static { p0 }, $SECTION_CLASS->isOwn($OBJECT_TYPE)Z
            move-result t0
            if-eqz t0, :other
            invoke-static { }, $PAGE_CLASS;->title()Ljava/lang/String;
            move-result-object t0
            return-object t0
            :other
            nop
        """
    )

    SectionEntryFingerprint.let {
        val method = it.method
        val (titleIndex, _, ordinalIndex, _, entryIndex) = it.instructionMatches.map { match -> match.index }
        val sectionRegister = method.getInstruction<FiveRegisterInstruction>(titleIndex).registerC
        method.requireUnchanged(sectionRegister, titleIndex + 1, entryIndex)
        val iconRegister = method.getInstruction<RegisterRangeInstruction>(entryIndex).startRegister + 2
        val ordinalRegister = method.getInstruction<OneRegisterInstruction>(ordinalIndex).registerA

        method.addInstructions(
            entryIndex,
            """
                invoke-static { v$sectionRegister }, $SECTION_CLASS->isOwn($OBJECT_TYPE)Z
                move-result t0
                if-eqz t0, :other
                const v$iconRegister, ${resourceId(ResourceType.DRAWABLE, ICON)}
                :other
                nop
            """
        )
        method.addInstructions(
            ordinalIndex + 1,
            """
                invoke-static { v$ordinalRegister }, $SECTION_CLASS->iconOrdinal(I)I
                move-result v$ordinalRegister
            """
        )
    }
}

/** Replaces the content of the page when the added section is open. */
private fun addSectionPage() {
    val method = SectionPageFingerprint.method
    val addItem = method.getInstruction<FiveRegisterInstruction>(SectionPageFingerprint.instructionMatches.last().index)
    val sectionIndex = method.indexOfFirst("section") {
        it.opcode == Opcode.IGET_OBJECT && it.getReference<FieldReference>()?.type == SectionsFingerprint.classDef.type
    }
    val section = method.getInstruction<TwoRegisterInstruction>(sectionIndex).registerA
    val result = method.instructions.last { it.opcode == Opcode.SGET_OBJECT }.getReference<FieldReference>()!!

    method.addInstructions(
        sectionIndex + 1,
        """
            invoke-static { v$section }, $SECTION_CLASS->isOwn($OBJECT_TYPE)Z
            move-result t0
            if-eqz t0, :other
            ${addItemSmali(addItem)}
            sget-object t0, $result
            return-object t0
            :other
            nop
        """
    )
}

// endregion

/** 2.7.1: puts the section after the advanced player settings. */
private fun addToSinglePage() {
    val method: MutableMethod = SinglePageFingerprint.method
    val index = SinglePageFingerprint.instructionMatches.last().index
    method.addInstructions(index + 1, addItemSmali(method.getInstruction<FiveRegisterInstruction>(index)))
}

/** Repeats a call that adds a composable to a list, with the settings. */
private fun addItemSmali(addItem: FiveRegisterInstruction): String {
    val reference = addItem.getReference<MethodReference>()!!
    return """
        invoke-static { }, $PAGE_CLASS;->item()$OBJECT_TYPE
        move-result-object t0
        check-cast t0, ${reference.parameterTypes[1]}
        invoke-static { v${addItem.registerC}, t0 }, $reference
    """
}
