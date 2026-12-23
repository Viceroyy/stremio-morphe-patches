package io.github.viceroyy.stremio.patches.settings

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.anyInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode

// The literals are the keys Compose generates from the places of the composables in the source code.

// region Components, in both versions.

/** A row with a switch: label, checked, listener, composer, changed. */
internal object ToggleFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "Z", "L", "L", "I"),
    filters = listOf(anyInstruction(literal(-891427508), literal(1076494820)))
)

/** A row with a text and a dialog to change it: label, state, title of the dialog, listener, composer, changed. */
internal object TextInputFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "L", "Ljava/lang/String;", "L", "L", "I"),
    filters = listOf(anyInstruction(literal(1032689587), literal(1721656091)))
)

// endregion

// region 2.7.1: one page with sections.

/** Title, icon, divider below, content, composer, changed, default. */
internal object TitledSectionFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("Ljava/lang/String;", "I", "Z", "L", "L", "I", "I"),
    filters = listOf(literal(1895561530))
)

/** Adds the sections to the page. The match is the advanced player settings, followed by its call. */
internal object SinglePageFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    filters = listOf(
        literal(1217706363),
        methodCall(opcode = Opcode.INVOKE_STATIC, parameters = listOf("L", "L"), returnType = "V")
    )
)

// endregion

// region 2.8.0: a list that opens a page for each section.

/** Modifier, padding, content, composer, changed, default. */
internal object PageColumnFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("L", "F", "L", "L", "I", "I"),
    filters = listOf(literal(-597166587))
)

/** Changed, composer. */
internal object DividerFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("I", "L"),
    filters = listOf(literal(1481342889))
)

/** Initializes the enum of the sections. */
internal object SectionsFingerprint : Fingerprint(
    name = "<clinit>",
    filters = listOf(
        string("Account"),
        string("Profiles"),
        string("Playback"),
        string("About"),
        opcode(Opcode.MOVE_RESULT_OBJECT),
        opcode(Opcode.SPUT_OBJECT, MatchAfterWithin(1)),
        opcode(Opcode.NEW_INSTANCE, MatchAfterWithin(1))
    )
)

/** The name of a section. */
internal object SectionTitleFingerprint : Fingerprint(
    isStatic = true,
    returnType = "Ljava/lang/String;",
    parameters = listOf("L", "L"),
    filters = listOf(string("Profiles"))
)

/** Composes the entry of a section in the list. */
internal object SectionEntryFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    filters = listOf(
        methodCall({ SectionTitleFingerprint.originalMethod }),
        methodCall(name = "ordinal"),
        opcode(Opcode.MOVE_RESULT, MatchAfterWithin(1)),
        opcode(Opcode.PACKED_SWITCH, MatchAfterWithin(1)),
        // Modifier, title, icon, value, color, onClick, composer, changed.
        methodCall(
            opcode = Opcode.INVOKE_STATIC_RANGE,
            parameters = listOf("L", "Ljava/lang/String;", "I", "Ljava/lang/String;", "L", "L", "L", "I"),
            returnType = "V"
        )
    )
)

/**
 * Adds the content of a section to its page. The matches are the open section, a switch over it and a call that
 * adds the content. The keys here change whenever the app changes the page, so none is used.
 */
internal object SectionPageFingerprint : Fingerprint(
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
    filters = listOf(
        fieldAccess(type = { SectionsFingerprint.classDef.type }, opcode = Opcode.IGET_OBJECT),
        methodCall(name = "ordinal"),
        opcode(Opcode.PACKED_SWITCH),
        methodCall(opcode = Opcode.INVOKE_STATIC, parameters = listOf("L", "L"), returnType = "V")
    )
)

// endregion
