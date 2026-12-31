package com.delyk.contactcopy.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal fun LazyListScope.changes(
    model: CopyViewModel,
    all: List<com.delyk.contactcopy.ui.Row>,
    visible: List<com.delyk.contactcopy.ui.Row>,
    query: String,
    section: Section?,
    ready: Boolean,
    onQuery: (String) -> Unit,
    onSection: (Section?) -> Unit,
) {
    if (!previewed(model, ready)) return
    notices(model)
    if (all.isEmpty()) {
        item(key = "none") { Hint("\u2713\nNo changes to make.") }
        return
    }
    item(key = "search") {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            placeholder = { Text("Search ${all.size} contacts") },
            singleLine = true,
            shape = CircleShape,
            trailingIcon = if (query.isEmpty()) null else {
                { TextButton(onClick = { onQuery("") }) { Text("\u2715") } }
            },
        )
    }
    item(key = "filters") {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = section == null, onClick = { onSection(null) }, label = { Text("All ${all.size}") })
            counts(all).forEach { (each, count) ->
                FilterChip(
                    selected = section == each,
                    onClick = { onSection(each) },
                    label = { Text("${if (each == Section.DELETE) each.title else each.tag} $count") },
                )
            }
        }
    }
    if (visible.isEmpty()) item(key = "nomatch") { Hint("Nothing matches that search.") }
    items(visible, key = { "${it.section}/${it.id}" }) { ContactCard(model, it) }
}

internal fun LazyListScope.decisions(model: CopyViewModel, rows: List<com.delyk.contactcopy.ui.Row>, ready: Boolean) {
    if (!previewed(model, ready)) return
    if (rows.isEmpty()) item(key = "none") { Hint("\u2713\nNothing needs your decision.") }
    items(rows, key = { "${it.section}/${it.id}" }) { ContactCard(model, it) }
}

private fun LazyListScope.previewed(model: CopyViewModel, ready: Boolean): Boolean {
    if (model.state.preview != null) return true
    if (!model.state.busy) {
        item(key = "hint") { Hint("No preview yet.") }
        item(key = "preview") { BigButton("Preview changes", ready, model::preview) }
    }
    return false
}

private fun LazyListScope.notices(model: CopyViewModel) {
    val preview = model.state.preview ?: return
    if (preview.plan.deletionsBlocked) {
        item(key = "blocked") {
            Banner(
                "Deletions are blocked: too many originals are missing. Check that sync is on for the source account.",
                error = true,
            )
        }
    }
    val notCopied = preview.source.flatMap { it.unsupported }.groupingBy { it.substringAfterLast('/') }.eachCount()
    if (notCopied.isNotEmpty()) {
        item(key = "unsupported") {
            Banner("Not copied: " + notCopied.entries.joinToString { "${it.key} (${it.value})" })
        }
    }
}
