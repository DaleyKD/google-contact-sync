package com.delyk.contactcopy.core

/** A contact as read from one account. */
data class Record(val contact: Contact, val fields: List<Field> = emptyList())

/** What is remembered about a pair between runs. */
data class Pairing(
    val sourceId: String,
    val targetId: String,
    val base: Base = emptyList(),
    val declined: List<Field> = emptyList(),
    /** The original's photo that was last written to the copy, and how the phone then saved it. */
    val photoFrom: String? = null,
    val photoAs: String? = null,
)

sealed interface PlanItem {
    data class Add(val sourceId: String) : PlanItem
    data class Match(val sourceId: String, val targetId: String, val changes: List<Change>) : PlanItem
    data class Update(val sourceId: String, val targetId: String, val changes: List<Change>) : PlanItem
    data class Decide(val sourceId: String, val candidateIds: List<String>) : PlanItem

    /** Unticked until the user asks for it. */
    data class Recreate(val sourceId: String) : PlanItem

    /** Unticked until the user asks for it. */
    data class Delete(val sourceId: String, val targetId: String) : PlanItem
}

data class Plan(val items: List<PlanItem>, val deletionsBlocked: Boolean = false)

/** The preview: everything a run would do. Reads only, changes nothing. */
fun buildPlan(source: List<Record>, target: List<Record>, pairings: List<Pairing> = emptyList()): Plan {
    val sourceById = source.associateBy { it.contact.id }
    val targetById = target.associateBy { it.contact.id }
    val pairingBySource = pairings.associateBy { it.sourceId }
    val results = matchContacts(
        source.map { it.contact },
        target.map { it.contact },
        pairings.map { Link(it.sourceId, it.targetId) },
    )

    fun changes(sourceId: String, targetId: String): List<Change> {
        val pairing = pairingBySource[sourceId]
        return detectChanges(
            base = pairing?.base.orEmpty(),
            source = sourceById.getValue(sourceId).fields,
            target = targetById.getValue(targetId).fields.map { field ->
                if (field.kind == Kind.PHOTO) pairing?.seenAs(field, sourceById.getValue(sourceId).fields) ?: field
                else field
            },
            declined = pairing?.declined.orEmpty(),
        )
    }

    val items = results.mapNotNull { result ->
        when (result) {
            is MatchResult.New -> PlanItem.Add(result.sourceId)
            is MatchResult.CopyMissing -> PlanItem.Recreate(result.sourceId)
            is MatchResult.NeedsDecision -> PlanItem.Decide(result.sourceId, result.candidateIds)
            is MatchResult.Matched ->
                PlanItem.Match(result.sourceId, result.targetId, changes(result.sourceId, result.targetId))
            is MatchResult.Linked ->
                changes(result.sourceId, result.targetId)
                    .takeIf { it.isNotEmpty() }
                    ?.let { PlanItem.Update(result.sourceId, result.targetId, it) }
        }
    }

    // A pair whose copy is gone has nothing left to delete, so it doesn't count either way.
    val withCopy = pairings.filter { it.targetId in targetById }
    val orphaned = withCopy.filterNot { it.sourceId in sourceById }
    // Losing this much at once looks like sync being off or an account removed, not real deletions.
    val blocked = orphaned.isNotEmpty() &&
        (source.isEmpty() || orphaned.size > 5 && orphaned.size * 2 > withCopy.size)
    if (blocked) return Plan(items, deletionsBlocked = true)

    // A copy that another original matches, or might match, is not up for deletion.
    val spokenFor = results.flatMap {
        when (it) {
            is MatchResult.Matched -> listOf(it.targetId)
            is MatchResult.NeedsDecision -> it.candidateIds
            else -> emptyList()
        }
    }.toSet()
    val deletions = orphaned
        .filter { it.targetId !in spokenFor }
        .map { PlanItem.Delete(it.sourceId, it.targetId) }

    return Plan(items + deletions)
}

/**
 * The phone recompresses a photo it saves, so the copy never matches the original byte for byte. Returns the
 * remembered original if the copy's photo [current] needs no attention of its own, otherwise null.
 */
private fun Pairing.seenAs(current: Field, source: List<Field>): Field? {
    val remembered = base.find { it.kind == Kind.PHOTO } ?: return null
    val stillOurCopy = current.value == photoAs
    // Once an original has been copied, a later change to the copy's photo is the user's own.
    val alreadyCopied = photoFrom != null && source.any { it.kind == Kind.PHOTO && it.value == photoFrom }
    return remembered.takeIf { stillOurCopy || alreadyCopied }
}
