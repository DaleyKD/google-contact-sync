package com.delyk.contactcopy.nightly

import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Plan
import com.delyk.contactcopy.core.PlanItem

/** What one unattended run did, and what it left for the user. */
data class Report(val added: Int, val updated: Int, val waiting: Set<String>)

/** [done] is the plan that was applied, [left] the one worked out afterwards. */
fun report(done: Plan, left: Plan): Report {
    fun writes(changes: List<Change>) = changes.any { it !is Change.Conflict }
    val updated = done.items.count {
        it is PlanItem.Update && writes(it.changes) || it is PlanItem.Match && writes(it.changes)
    }
    // A copy the user deleted stays deleted unless they ask, so it isn't waiting for anything.
    val waiting = left.items.mapNotNull { item ->
        when (item) {
            is PlanItem.Decide -> "decide:${item.sourceId}"
            is PlanItem.Delete -> "delete:${item.sourceId}"
            is PlanItem.Update -> "conflict:${item.sourceId}".takeIf { item.changes.any { it is Change.Conflict } }
            else -> null
        }
    }.toSet()
    return Report(done.items.count { it is PlanItem.Add }, updated, waiting)
}

fun summary(report: Report): String {
    val copied = "Added ${report.added}, updated ${report.updated}.".takeIf { report.added + report.updated > 0 }
    val waiting = "${report.waiting.size} waiting for you.".takeIf { report.waiting.isNotEmpty() }
    return listOfNotNull(copied, waiting).joinToString(" ").ifEmpty { "Nothing to copy." }
}

/** Only something new is worth another notification. */
fun worthTelling(waiting: Set<String>, alreadyTold: Set<String>): Boolean = !alreadyTold.containsAll(waiting)
