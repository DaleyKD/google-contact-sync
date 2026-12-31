package com.delyk.contactcopy.core

import java.text.Normalizer

/** The parts of a contact that decide whether two records are the same person or business. */
data class Contact(
    val id: String,
    val name: String = "",
    val emails: List<String> = emptyList(),
    val phones: List<String> = emptyList(),
)

/** A pairing remembered from an earlier run. */
data class Link(val sourceId: String, val targetId: String)

sealed interface MatchResult {
    val sourceId: String

    /** Paired on an earlier run, and both sides still exist. */
    data class Linked(override val sourceId: String, val targetId: String) : MatchResult

    /** A clear single match, to be shown in the preview. */
    data class Matched(override val sourceId: String, val targetId: String) : MatchResult

    /** Could be one of these. The user decides. */
    data class NeedsDecision(override val sourceId: String, val candidateIds: List<String>) : MatchResult

    /** Nothing like it in the target: copy it. */
    data class New(override val sourceId: String) : MatchResult

    /** It was copied before, but the copy is gone. Not recreated without the user's say. */
    data class CopyMissing(override val sourceId: String) : MatchResult
}

/**
 * Says, for every source contact, which target contact it goes with. Results are in source order.
 *
 * A match is proposed only when it is clear from both sides: the same name plus a shared email or phone
 * (or the same name when neither has either), and no rival on either side. Anything weaker is left to the user.
 */
fun matchContacts(source: List<Contact>, target: List<Contact>, links: List<Link> = emptyList()): List<MatchResult> {
    val sourceIds = source.map { it.id }.toSet()
    val targetIds = target.map { it.id }.toSet()
    val linkBySource = links.associateBy { it.sourceId }
    // A link whose original is gone no longer reserves its copy.
    val reserved = links.filter { it.sourceId in sourceIds }.map { it.targetId }.toSet()

    val unlinked = source.filterNot { it.id in linkBySource }.map(::Keys)
    val available = target.filterNot { it.id in reserved }.map(::Keys)

    val strongTargets = unlinked.associate { s -> s.id to available.filter { s.stronglyMatches(it) }.map { it.id } }
    val strongSourceCount = strongTargets.values.flatten().groupingBy { it }.eachCount()
    val matched = strongTargets
        .mapNotNull { (sourceId, ids) -> ids.singleOrNull()?.takeIf { strongSourceCount[it] == 1 }?.let { sourceId to it } }
        .toMap()
    val claimed = matched.values.toSet()
    val keysBySource = unlinked.associateBy { it.id }

    return source.map { contact ->
        val link = linkBySource[contact.id]
        if (link != null) {
            if (link.targetId in targetIds) MatchResult.Linked(contact.id, link.targetId)
            else MatchResult.CopyMissing(contact.id)
        } else {
            matched[contact.id]?.let { MatchResult.Matched(contact.id, it) } ?: run {
                val keys = keysBySource.getValue(contact.id)
                val candidates = available.filter { it.id !in claimed && keys.resembles(it) }.map { it.id }
                if (candidates.isEmpty()) MatchResult.New(contact.id)
                else MatchResult.NeedsDecision(contact.id, candidates)
            }
        }
    }
}

/** A contact reduced to comparable values, so that formatting differences don't matter. */
private class Keys(contact: Contact) {
    val id = contact.id
    private val name = Normalizer.normalize(contact.name, Normalizer.Form.NFC)
        .trim().replace(Regex("\\s+"), " ").lowercase()
    private val emails = contact.emails.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
    private val phones = contact.phones.map(::phoneKey).filter { it.isNotEmpty() }.toSet()

    private fun sameName(other: Keys) = name.isNotEmpty() && name == other.name

    private fun sharesDetail(other: Keys) =
        emails.any { it in other.emails } || phones.any { it in other.phones }

    private fun hasNoDetails() = emails.isEmpty() && phones.isEmpty()

    fun stronglyMatches(other: Keys) =
        sameName(other) && (sharesDetail(other) || hasNoDetails() && other.hasNoDetails())

    fun resembles(other: Keys) = sameName(other) || sharesDetail(other)
}

/** Digits only, without the North American country code. */
internal fun phoneKey(phone: String): String {
    val digits = phone.filter { it.isDigit() }
    return if (digits.length == 11 && digits.startsWith("1")) digits.drop(1) else digits
}
