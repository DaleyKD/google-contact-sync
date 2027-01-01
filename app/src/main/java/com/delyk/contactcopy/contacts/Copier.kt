package com.delyk.contactcopy.contacts

import android.content.ContentResolver
import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import com.delyk.contactcopy.core.Pairing
import com.delyk.contactcopy.core.Plan
import com.delyk.contactcopy.core.PlanItem
import com.delyk.contactcopy.core.buildPlan
import com.delyk.contactcopy.core.detectChanges

/** What a run would do, with the contacts it was worked out from. */
data class Preview(val plan: Plan, val source: List<ReadContact>, val target: List<ReadContact>)

/** The user's ticks. Anything not mentioned is left alone. Contacts are named by their source ID. */
data class Choices(
    /** Additions, matches and updates the user unticked. */
    val skip: Set<String> = emptySet(),
    val delete: Set<String> = emptySet(),
    val recreate: Set<String> = emptySet(),
    /** For a doubtful match: the target contact it is, or null to copy it as new. */
    val decisions: Map<String, String?> = emptyMap(),
    /** Conflicts to settle with the source's value. */
    val useSource: Map<String, Set<Change.Conflict>> = emptyMap(),
    /** Conflicts to settle by keeping Gmail's value, and not asking again. */
    val keepMine: Map<String, Set<Change.Conflict>> = emptyMap(),
)

sealed interface ApplyResult {
    data object Done : ApplyResult

    /** Contacts changed since the preview. Nothing was written. */
    data class Stale(val preview: Preview) : ApplyResult
}

/** Preview and apply for one source and target account. */
class Copier(
    resolver: ContentResolver,
    private val store: MatchStore,
    private val source: AccountRef,
    private val target: AccountRef,
) {
    init {
        require(source != target) { "Source and target must be different accounts" }
    }

    private val reader = ContactsReader(resolver)
    private val writer = ContactsWriter(resolver, target)

    /** Reads both accounts and works out what a run would do. Changes nothing. */
    fun preview(): Preview {
        val from = reader.read(source)
        val to = reader.read(target)
        val pairings = store.load(source, target).map { it.resolve(from, to) }
        return Preview(buildPlan(from.map { it.record }, to.map { it.record }, pairings), from, to)
    }

    fun apply(
        preview: Preview,
        choices: Choices = Choices(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        // One writer at a time: the nightly run can start while the app is open.
    ): ApplyResult = synchronized(WRITING) { write(preview, choices, onProgress) }

    private fun write(preview: Preview, choices: Choices, onProgress: (done: Int, total: Int) -> Unit): ApplyResult {
        val now = preview()
        if (now != preview) return ApplyResult.Stale(now)

        val chosenTargets = choices.decisions.values.filterNotNull()
        require(chosenTargets.size == chosenTargets.toSet().size) { "Two contacts were given the same match" }

        val from = now.source.associateBy { it.record.contact.id }
        val to = now.target.associateBy { it.record.contact.id }
        // Keyed by the source contact's current ID, or the stored one if it is gone.
        val pairs = store.load(source, target)
            .associateBy { it.resolve(now.source, now.target).sourceId }
            .toMutableMap()

        fun save() = store.save(source, target, pairs.values.toList())

        /** What to remember after writing [sourceId]'s picture to a copy. */
        fun written(sourceId: String, targetRawId: Long): Pair<String?, String?> =
            from.getValue(sourceId).record.fields.find { it.kind == Kind.PHOTO }?.value to
                reader.photo(targetRawId)?.let(::fingerprint)

        fun pair(
            sourceId: String,
            targetRawId: Long,
            targetId: String?,
            declined: List<Field> = emptyList(),
            photo: Pair<String?, String?> = pairs[sourceId].let { it?.photoFrom to it?.photoAs },
        ) {
            val original = from.getValue(sourceId)
            // A copy belongs to one original: drop any older claim on it.
            pairs.values.removeAll { it.targetRawId == targetRawId }
            pairs[sourceId] = StoredPair(
                original.sourceId, original.rawContactId, targetId, targetRawId, original.record.fields, declined,
                photo.first, photo.second,
            )
            // Saved after every contact, so an interrupted run remembers what it has done.
            save()
        }

        fun picture(sourceId: String) = from.getValue(sourceId).let { original ->
            if (original.record.fields.none { it.kind == Kind.PHOTO }) null else reader.photo(original.rawContactId)
        }

        fun copy(sourceId: String) {
            val id = writer.create(from.getValue(sourceId).record.fields, picture(sourceId))
            pair(sourceId, id, targetId = null, photo = written(sourceId, id))
        }

        fun follow(sourceId: String, targetId: String, changes: List<Change>) {
            val copy = to.getValue(targetId)
            val keep = choices.keepMine[sourceId].orEmpty()
            val take = choices.useSource[sourceId].orEmpty()
            val settled = changes.mapNotNull { change ->
                when {
                    change !is Change.Conflict -> change
                    change !in take -> null
                    else -> change.target?.let { Change.Replace(it, change.source) } ?: Change.Add(change.source)
                }
            }
            val wrotePhoto = settled.any {
                it is Change.Add && it.field.kind == Kind.PHOTO || it is Change.Replace && it.new.kind == Kind.PHOTO
            }
            if (settled.isNotEmpty()) {
                writer.update(copy.rawContactId, settled, if (wrotePhoto) picture(sourceId) else null)
            }

            val wanted = from.getValue(sourceId).record.fields
            val kept = changes.filterIsInstance<Change.Conflict>().filter { it in keep }.map { it.source }
            val declined = (pairs[sourceId]?.declined.orEmpty() + kept).filter { it in wanted }.distinct()
            if (wrotePhoto) {
                pair(sourceId, copy.rawContactId, copy.sourceId, declined, written(sourceId, copy.rawContactId))
            } else {
                pair(sourceId, copy.rawContactId, copy.sourceId, declined)
            }
        }

        // What will actually be acted on, so that the count can be shown as it goes.
        val total = now.plan.items.count { item ->
            when (item) {
                is PlanItem.Add -> item.sourceId !in choices.skip
                is PlanItem.Match -> item.sourceId !in choices.skip
                // Nothing but unanswered differences: nothing to write.
                is PlanItem.Update -> item.sourceId !in choices.skip && (
                    item.changes.any { it !is Change.Conflict } ||
                        item.sourceId in choices.useSource || item.sourceId in choices.keepMine
                    )
                is PlanItem.Recreate -> item.sourceId in choices.recreate
                is PlanItem.Decide -> item.sourceId in choices.decisions
                is PlanItem.Delete -> item.sourceId in choices.delete
            }
        }
        var done = 0
        onProgress(done, total)
        fun finished() = onProgress(++done, total)

        val inPlan = mutableSetOf<String>()
        for (item in now.plan.items) {
            val skipped = when (item) {
                is PlanItem.Add -> item.sourceId
                is PlanItem.Match -> item.sourceId
                is PlanItem.Update -> item.sourceId
                else -> null
            }?.takeIf { it in choices.skip }
            if (skipped != null) {
                inPlan += skipped
                continue
            }
            when (item) {
                is PlanItem.Add -> {
                    copy(item.sourceId.also(inPlan::add))
                    finished()
                }
                is PlanItem.Match -> {
                    follow(item.sourceId.also(inPlan::add), item.targetId, item.changes)
                    finished()
                }
                is PlanItem.Update -> {
                    follow(item.sourceId.also(inPlan::add), item.targetId, item.changes)
                    // An update left with only unanswered differences was not counted.
                    if ((item.changes.any { it !is Change.Conflict } ||
                            item.sourceId in choices.useSource || item.sourceId in choices.keepMine)
                    ) finished()
                }
                is PlanItem.Recreate -> {
                    inPlan += item.sourceId
                    if (item.sourceId in choices.recreate) {
                        copy(item.sourceId)
                        finished()
                    }
                }
                is PlanItem.Decide -> {
                    inPlan += item.sourceId
                    if (item.sourceId !in choices.decisions) continue
                    val chosen = choices.decisions[item.sourceId]
                    if (chosen == null) {
                        copy(item.sourceId)
                    } else {
                        require(chosen in item.candidateIds) { "Not one of the candidates" }
                        val changes = detectChanges(
                            emptyList(), from.getValue(item.sourceId).record.fields, to.getValue(chosen).record.fields,
                        )
                        follow(item.sourceId, chosen, changes)
                    }
                    finished()
                }
                is PlanItem.Delete -> {
                    if (item.sourceId !in choices.delete) continue
                    writer.delete(to.getValue(item.targetId).rawContactId)
                    pairs -= item.sourceId
                    save()
                    finished()
                }
            }
        }

        // Pairs that needed nothing: remember the originals as they are now, and the copies' newest IDs.
        for ((sourceId, stored) in pairs.toMap()) {
            val original = from[sourceId] ?: continue
            val copy = now.target.find { it.rawContactId == stored.targetRawId || it.sourceId == stored.targetId && it.sourceId != null }
            if (copy == null || sourceId in inPlan) continue
            pairs[sourceId] = stored.copy(
                sourceId = original.sourceId, sourceRawId = original.rawContactId,
                targetId = copy.sourceId, targetRawId = copy.rawContactId, base = original.record.fields,
            )
        }
        save()
        return ApplyResult.Done
    }

    private companion object {
        val WRITING = Any()
    }

    /** The stored pair in terms of the IDs the contacts have now. */
    private fun StoredPair.resolve(from: List<ReadContact>, to: List<ReadContact>) = Pairing(
        sourceId = currentId(from, sourceId, sourceRawId),
        targetId = currentId(to, targetId, targetRawId),
        base = base,
        declined = declined,
        photoFrom = photoFrom,
        photoAs = photoAs,
    )

    private fun currentId(contacts: List<ReadContact>, accountId: String?, rawId: Long): String {
        val found = contacts.find { accountId != null && it.sourceId == accountId }
            ?: contacts.find { it.rawContactId == rawId }
        return found?.record?.contact?.id ?: accountId ?: "local:$rawId"
    }
}
