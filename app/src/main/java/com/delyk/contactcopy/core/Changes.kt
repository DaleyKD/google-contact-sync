package com.delyk.contactcopy.core

/** What a detail is. A contact has at most one of the [single] kinds. */
enum class Kind(val single: Boolean = false) {
    NAME(single = true), NICKNAME(single = true), NOTE(single = true), PHOTO(single = true), FILE_AS(single = true), GOOGLE_EXTRA(single = true),
    PHONE, EMAIL, ADDRESS, RELATION, ORGANIZATION, EVENT, WEBSITE, CHAT, CUSTOM, LABEL, STAR,
}

/** One detail. [label] is "home", "birthday", "spouse" and so on. */
data class Field(val kind: Kind, val value: String, val label: String = "")

/** What is remembered about a pair: the source details as last seen, including any the user turned down. */
typealias Base = List<Field>

sealed interface Change {
    data class Add(val field: Field) : Change
    data class Remove(val field: Field) : Change
    data class Replace(val old: Field, val new: Field) : Change

    /** The detail was changed in Gmail as well. [target] is null if it was removed there. */
    data class Conflict(val source: Field, val target: Field?) : Change
}

/**
 * What must happen to the target so it follows the source, leaving the user's own additions alone.
 * [declined] holds source details the user chose not to apply; they aren't raised again until they change.
 */
fun detectChanges(base: Base, source: List<Field>, target: List<Field>, declined: List<Field> = emptyList()): List<Change> {
    val removals = mutableListOf<Change>()
    val others = mutableListOf<Change>()

    fun conflict(wanted: Field, current: Field?) {
        if (declined.none { it.sameSlot(wanted) && it.sameContent(wanted) }) others += Change.Conflict(wanted, current)
    }

    for (wanted in source.distinctBy { it.slot() }) {
        val current = target.find { it.sameSlot(wanted) }
        val copied = base.find { it.sameSlot(wanted) }
        when {
            current == null ->
                if (copied == null || !copied.sameContent(wanted)) others += Change.Add(wanted)
                else conflict(wanted, null)
            current.sameContent(wanted) -> Unit
            // Gmail still holds what was copied, so only the source moved.
            copied != null && current.sameContent(copied) -> others += Change.Replace(current, wanted)
            // A different one-of-a-kind value, or a label edited in Gmail.
            wanted.kind.single || copied != null -> conflict(wanted, current)
        }
    }

    for (copied in base.distinctBy { it.slot() }) {
        if (source.any { it.sameSlot(copied) }) continue
        val current = target.find { it.sameSlot(copied) } ?: continue
        if (current.sameContent(copied)) removals += Change.Remove(current)
    }

    return removals + others
}

/** Which detail this is: the kind alone for one-of-a-kind details, otherwise the kind and value. */
private fun Field.slot(): Pair<Kind, String> = kind to if (kind.single) "" else comparable()

private fun Field.sameSlot(other: Field) = slot() == other.slot()

private fun Field.sameContent(other: Field) = comparable() == other.comparable() && label == other.label

/** The value with differences that don't matter taken out. */
private fun Field.comparable(): String = when (kind) {
    Kind.PHONE -> phoneKey(value).ifEmpty { value.trim() }
    Kind.EMAIL -> value.trim().lowercase()
    else -> value.trim()
}
