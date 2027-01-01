package com.delyk.contactcopy.ui

import com.delyk.contactcopy.contacts.SEPARATOR
import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind

/** One line of a contact: the value, and what it is underneath. */
data class Detail(val value: String, val caption: String)

private const val DOT = " \u00B7 "

fun describe(field: Field): Detail {
    if (field.kind == Kind.STAR) return Detail("Starred", "")
    // The value is only a fingerprint of the picture.
    if (field.kind == Kind.PHOTO) return Detail("Included", "Photo")
    if (field.kind == Kind.GOOGLE_EXTRA) {
        // Numbers in here are Google's own codes; only the words mean anything to a reader.
        val words = field.value.split(SEPARATOR).filter { it.isNotBlank() && it.toIntOrNull() == null }
        return Detail(words.joinToString(" ").ifEmpty { "Included" }, "Google extra")
    }
    val label = labelName(field)
    // "Birthday" says enough without "Date" in front.
    val kind = if (field.kind == Kind.EVENT && label.isNotEmpty()) "" else title(field.kind)
    val value = field.value.split(SEPARATOR).filter { it.isNotBlank() }.joinToString(" ")
    return Detail(value, listOf(kind, label).filter { it.isNotEmpty() }.joinToString(DOT))
}

/** A change other than a conflict, which is asked about with [question]. */
fun describe(change: Change): Detail = when (change) {
    is Change.Add -> describe(change.field).prefixed("Add")
    is Change.Remove -> describe(change.field).prefixed("Remove")
    is Change.Replace -> if (change.new.kind == Kind.PHOTO) Detail("New photo", "Change${DOT}Photo") else {
        val old = describe(change.old)
        val new = describe(change.new)
        val before = if (old.value == new.value) old.caption else old.value
        Detail(new.value, listOf("Change", new.caption, "was $before").joinToString(DOT))
    }
    is Change.Conflict -> describe(change.source)
}

private fun Detail.prefixed(verb: String) =
    copy(caption = listOf(verb, caption).filter { it.isNotEmpty() }.joinToString(DOT))

fun question(conflict: Change.Conflict): String {
    if (conflict.source.kind == Kind.PHOTO) {
        return if (conflict.target == null) "Photo: the original has one, Gmail has none"
        else "Photo: the original and Gmail have different photos"
    }
    val source = describe(conflict.source)
    val target = conflict.target?.let(::describe)
    // The same value under two labels differs only in the label.
    val labelsDiffer = target?.value == source.value
    val original = if (labelsDiffer) source.caption else source.value
    val gmail = if (labelsDiffer) target.caption else target?.value
    return "${source.caption}: the original has $original, Gmail has ${gmail ?: "nothing"}"
}

/** What a kind of detail is called. */
fun title(kind: Kind): String = when (kind) {
    Kind.RELATION -> "Relationship"
    Kind.ORGANIZATION -> "Company"
    Kind.EVENT -> "Date"
    Kind.CUSTOM -> "Custom field"
    Kind.FILE_AS -> "File as"
    Kind.GOOGLE_EXTRA -> "Google extra"
    else -> kind.name.lowercase().replaceFirstChar { it.uppercase() }
}

/** Android stores a standard label as a number, kept here as "#2". */
private fun labelName(field: Field): String {
    if (field.kind == Kind.CHAT) return ""
    if (!field.label.startsWith("#")) return field.label
    val names = when (field.kind) {
        Kind.PHONE -> mapOf(1 to "Home", 2 to "Mobile", 3 to "Work", 4 to "Work fax", 5 to "Home fax", 7 to "Other", 12 to "Main")
        Kind.EMAIL -> mapOf(1 to "Home", 2 to "Work", 3 to "Other", 4 to "Mobile")
        Kind.ADDRESS -> mapOf(1 to "Home", 2 to "Work", 3 to "Other")
        Kind.EVENT -> mapOf(1 to "Anniversary", 2 to "Other", 3 to "Birthday")
        Kind.RELATION -> mapOf(
            1 to "Assistant", 2 to "Brother", 3 to "Child", 4 to "Domestic partner", 5 to "Father", 6 to "Friend",
            7 to "Manager", 8 to "Mother", 9 to "Parent", 10 to "Partner", 11 to "Referred by", 12 to "Relative",
            13 to "Sister", 14 to "Spouse",
        )
        else -> emptyMap()
    }
    return field.label.drop(1).toIntOrNull()?.let(names::get).orEmpty()
}
