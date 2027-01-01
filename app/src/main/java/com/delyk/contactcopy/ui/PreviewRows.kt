package com.delyk.contactcopy.ui

import com.delyk.contactcopy.contacts.AccountRef
import com.delyk.contactcopy.contacts.Choices
import com.delyk.contactcopy.contacts.Preview
import com.delyk.contactcopy.contacts.ReadContact
import com.delyk.contactcopy.contacts.SEPARATOR
import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Kind
import com.delyk.contactcopy.core.PlanItem

/** The preview's headings, in the order shown: what needs the user comes first. */
enum class Section(val title: String) {
    DECIDE("Needs your decision"),
    DELETE("Deletions"),
    RECREATE("Deleted in Gmail (tick to copy again)"),
    UPDATE("Update"),
    MATCH("Match"),
    ADD("Add"),
}

/** Which part of a name puts contacts in order. */
enum class SortBy(val title: String) {
    FIRST_NAME("First name"),
    LAST_NAME("Last name"),
}

data class Candidate(val id: String, val name: String, val details: List<Detail> = emptyList())

/** The contact already in the target account that an original was matched with. */
data class Existing(val name: String, val details: List<Detail>)

/** One contact in the preview. [ticked] is null for a doubtful match, which has [candidates] instead. */
data class Row(
    val section: Section,
    val id: String,
    val name: String,
    val details: List<Detail> = emptyList(),
    val ticked: Boolean? = null,
    val candidates: List<Candidate> = emptyList(),
    val conflicts: List<Change.Conflict> = emptyList(),
    /** The raw contacts holding this row's pictures, where there are any. */
    val originalPhoto: Long? = null,
    val copyPhoto: Long? = null,
    val existing: Existing? = null,
    /** What the row is ordered by within its heading. */
    val sortName: String = "",
)

fun rows(preview: Preview, choices: Choices, sortBy: SortBy = SortBy.FIRST_NAME): List<Row> {
    val source = preview.source.associateBy { it.record.contact.id }
    val target = preview.target.associateBy { it.record.contact.id }
    fun name(contact: ReadContact?) = contact?.record?.contact?.name.orEmpty().ifBlank { "(no name)" }
    fun details(contact: ReadContact?) =
        contact?.record?.fields.orEmpty().filter { it.kind != Kind.NAME }.sortedBy { it.kind == Kind.PHOTO }
            .map { describe(it) }
    fun pictured(contact: ReadContact?) =
        contact?.takeIf { c -> c.record.fields.any { it.kind == Kind.PHOTO } }?.rawContactId

    fun changed(section: Section, sourceId: String, changes: List<Change>) = Row(
        section,
        sourceId,
        name(source[sourceId]),
        details = changes.filterNot { it is Change.Conflict }.map { describe(it) },
        ticked = sourceId !in choices.skip,
        conflicts = changes.filterIsInstance<Change.Conflict>(),
    )

    return preview.plan.items.map { item ->
        val (sourceId, targetId) = when (item) {
            is PlanItem.Add -> item.sourceId to null
            is PlanItem.Match -> item.sourceId to item.targetId
            is PlanItem.Update -> item.sourceId to item.targetId
            is PlanItem.Recreate -> item.sourceId to null
            is PlanItem.Delete -> null to item.targetId
            is PlanItem.Decide -> item.sourceId to item.candidateIds.singleOrNull()
        }
        val row = when (item) {
            is PlanItem.Add -> Row(
                Section.ADD, item.sourceId, name(source[item.sourceId]),
                details = details(source[item.sourceId]),
                ticked = item.sourceId !in choices.skip,
            )
            is PlanItem.Match -> changed(Section.MATCH, item.sourceId, item.changes).copy(
                existing = Existing(name(target[item.targetId]), details(target[item.targetId])),
            )
            is PlanItem.Update -> changed(Section.UPDATE, item.sourceId, item.changes)
            is PlanItem.Recreate -> Row(
                Section.RECREATE, item.sourceId, name(source[item.sourceId]),
                ticked = item.sourceId in choices.recreate,
            )
            is PlanItem.Delete -> Row(
                Section.DELETE, item.sourceId, name(target[item.targetId]),
                details = details(target[item.targetId]),
                ticked = item.sourceId in choices.delete,
            )
            is PlanItem.Decide -> Row(
                Section.DECIDE, item.sourceId, name(source[item.sourceId]),
                details = details(source[item.sourceId]),
                candidates = item.candidateIds.map { Candidate(it, name(target[it]), details(target[it])) },
            )
        }
        // A deletion has no original left, so it goes by the copy's name.
        val named = if (item is PlanItem.Delete) target[targetId] else source[sourceId]
        row.copy(
            originalPhoto = pictured(source[sourceId]),
            copyPhoto = pictured(target[targetId]),
            sortName = sortName(named, row.name, sortBy),
        )
    }.sortedWith(compareBy<Row> { it.section }.thenBy { it.sortName })
}

/** Titles such as "Dr." are left out. A contact with no name parts, such as a business, goes by [shown]. */
private fun sortName(contact: ReadContact?, shown: String, sortBy: SortBy): String {
    // Held in the order of NAME_COLUMNS: prefix, given, middle, family, then the rest.
    val parts = contact?.record?.fields?.find { it.kind == Kind.NAME }?.value?.split(SEPARATOR).orEmpty()
    fun part(index: Int) = parts.getOrNull(index).orEmpty()
    val (given, middle, family) = Triple(part(1), part(2), part(3))
    val ordered = when (sortBy) {
        SortBy.FIRST_NAME -> listOf(given, middle, family)
        SortBy.LAST_NAME -> listOf(family, given, middle)
    }
    return ordered.filter { it.isNotBlank() }.joinToString(" ").ifEmpty { shown }.lowercase()
}

/** How many contacts Apply would act on. */
fun pendingCount(rows: List<Row>, choices: Choices): Int = rows.count { row ->
    when {
        row.section == Section.DECIDE -> row.id in choices.decisions
        row.ticked != true -> false
        // Nothing but unanswered conflicts: nothing would be written.
        row.details.isEmpty() && row.conflicts.isNotEmpty() && row.section == Section.UPDATE ->
            row.id in choices.useSource || row.id in choices.keepMine
        else -> true
    }
}

private fun Set<String>.flip(id: String) = if (id in this) this - id else this + id

fun Choices.toggle(row: Row): Choices = when (row.section) {
    Section.ADD, Section.MATCH, Section.UPDATE -> copy(skip = skip.flip(row.id))
    Section.DELETE -> copy(delete = delete.flip(row.id))
    Section.RECREATE -> copy(recreate = recreate.flip(row.id))
    Section.DECIDE -> this
}

/** [targetId] null means "copy as new". */
fun Choices.decide(sourceId: String, targetId: String?): Choices = copy(decisions = decisions + (sourceId to targetId))

fun Choices.undecide(sourceId: String): Choices = copy(decisions = decisions - sourceId)

fun Choices.settle(sourceId: String, conflict: Change.Conflict, keepMine: Boolean): Choices {
    val mine = this.keepMine[sourceId].orEmpty()
    val theirs = useSource[sourceId].orEmpty()
    return copy(
        keepMine = this.keepMine + (sourceId to if (keepMine) mine + conflict else mine - conflict),
        useSource = useSource + (sourceId to if (keepMine) theirs - conflict else theirs + conflict),
    )
}

private fun Choices.answered(id: String, conflict: Change.Conflict) =
    conflict in keepMine[id].orEmpty() || conflict in useSource[id].orEmpty()

/** How many differences of each kind still wait for an answer. */
fun differences(rows: List<Row>, choices: Choices): List<Pair<Kind, Int>> =
    rows.flatMap { row -> row.conflicts.filterNot { choices.answered(row.id, it) }.map { it.source.kind } }
        .groupingBy { it }.eachCount().toList().sortedBy { it.first }

/** Answers every difference of one kind that has no answer yet. Those already answered are left as they are. */
fun Choices.settleAll(rows: List<Row>, kind: Kind, keepMine: Boolean): Choices =
    rows.fold(this) { all, row ->
        row.conflicts.filter { it.source.kind == kind && !all.answered(row.id, it) }
            .fold(all) { choices, conflict -> choices.settle(row.id, conflict, keepMine) }
    }

/** Takes back the answers to differences. Doubtful matches stay decided. */
fun Choices.clearAnswers(): Choices = copy(useSource = emptyMap(), keepMine = emptyMap())

private val TICKABLE_TOGETHER = setOf(Section.ADD, Section.MATCH, Section.UPDATE)

/** Ticks or unticks additions, matches and updates. Deletions and recreations are only ever ticked one at a time. */
fun Choices.tickAll(rows: List<Row>, ticked: Boolean): Choices {
    val ids = rows.filter { it.section in TICKABLE_TOGETHER }.map { it.id }.toSet()
    return copy(skip = if (ticked) skip - ids else skip + ids)
}

/** The one line shown under a name until the row is opened. */
fun summary(row: Row): String {
    if (row.conflicts.isNotEmpty()) return "Needs your choice"
    row.existing?.let { existing ->
        val match = if (existing.name == row.name) "Already in Gmail" else "Matches ${existing.name}"
        val changes = row.details.size
        return if (changes == 0) match else "$match \u00B7 $changes ${if (changes == 1) "change" else "changes"}"
    }
    val first = row.details.firstOrNull()?.value ?: return ""
    return if (row.details.size == 1) first else "$first  +${row.details.size - 1} more"
}

fun applyLabel(count: Int): String = when (count) {
    0 -> "Nothing selected"
    1 -> "Apply 1 change"
    else -> "Apply $count changes"
}

/** How many contacts are under each heading, in the order shown. */
fun counts(rows: List<Row>): List<Pair<Section, Int>> =
    Section.entries.map { section -> section to rows.count { it.section == section } }.filter { it.second > 0 }

/** Rows the user has to answer: doubtful matches and differing values. */
fun decisionRows(rows: List<Row>): List<Row> = rows.filter { it.needsAnswer }

fun changeRows(rows: List<Row>): List<Row> = rows.filterNot { it.needsAnswer }

val Row.needsAnswer: Boolean get() = section == Section.DECIDE || conflicts.isNotEmpty()

fun unanswered(rows: List<Row>, choices: Choices): Int = decisionRows(rows).count { row ->
    if (row.section == Section.DECIDE) row.id !in choices.decisions
    else row.conflicts.any {
        it !in choices.keepMine[row.id].orEmpty() && it !in choices.useSource[row.id].orEmpty()
    }
}

fun filter(rows: List<Row>, query: String, section: Section? = null): List<Row> {
    val wanted = query.trim()
    return rows.filter { row ->
        (section == null || row.section == section) &&
            (row.name.contains(wanted, ignoreCase = true) || row.details.any { "${it.value} ${it.caption}".contains(wanted, ignoreCase = true) })
    }
}

/** The home screen's tiles: everything to be answered first, then the other changes by heading. */
fun tiles(rows: List<Row>): List<Pair<Section, Int>> {
    val answers = decisionRows(rows).size
    return listOfNotNull((Section.DECIDE to answers).takeIf { answers > 0 }) + counts(changeRows(rows))
}

/** What will happen to this contact, in words. [from] and [to] are the account names. */
fun explain(section: Section, from: String, to: String): String = when (section) {
    Section.DECIDE -> "$to has a contact that might be the same person."
    Section.DELETE -> "No longer in $from. Tick to delete the copy in $to, or leave it unticked to keep it."
    Section.RECREATE -> "You deleted this copy from $to. Tick to copy it from $from again."
    Section.UPDATE -> "The copy in $to will be updated."
    Section.MATCH -> "Already in $to, so the two will be linked, not copied twice."
    Section.ADD -> "Will be added to $to."
}

fun tickLabels(shown: List<Row>, all: List<Row>): Pair<String, String> {
    if (shown.size == all.size) return "Select all" to "Deselect all"
    val count = shown.count { it.section in TICKABLE_TOGETHER }
    return "Select these $count" to "Deselect these $count"
}

/** The accounts to list when choosing: Google's, or whatever holds contacts on a phone with none. */
fun offered(accounts: List<AccountRef>): List<AccountRef> =
    accounts.filter { it.type == "com.google" }.ifEmpty { accounts }

/** The accounts holding contacts, plus every Google account signed in on the phone. */
fun everyAccount(withContacts: List<AccountRef>, google: List<String>): List<AccountRef> =
    (withContacts + google.map { AccountRef(it, "com.google") }).distinct().sortedBy { it.name.lowercase() }
