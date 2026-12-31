package com.delyk.contactcopy.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal fun LazyListScope.home(
    state: ScreenState,
    rows: List<com.delyk.contactcopy.ui.Row>,
    ready: Boolean,
    onSettings: () -> Unit,
    onOpen: (Section) -> Unit,
    onPreview: () -> Unit,
) {
    item(key = "route") {
        Card(
            Modifier.fillMaxWidth().padding(16.dp).clickable(onClick = onSettings),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf("From" to state.source, "To" to state.target).forEach { (end, account) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Avatar(account?.name ?: "?")
                        Column {
                            Text(end, style = MaterialTheme.typography.labelMedium)
                            Text(account?.name ?: "Choose an account", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }
    if (state.preview == null) {
        item(key = "hint") { Hint("Preview to see what would change.\nNothing changes until you apply.") }
    } else if (rows.isEmpty()) {
        item(key = "done") { Hint("\u2713\nEverything is up to date.") }
    } else {
        // Two tiles to a line.
        tiles(rows).chunked(2).forEach { pair ->
            item(key = pair.first().first.name) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    pair.forEach { (section, count) ->
                        Card(Modifier.weight(1f).clickable { onOpen(section) }) {
                            Column(Modifier.padding(16.dp)) {
                                Text("$count", style = MaterialTheme.typography.displaySmall, color = tagColor(section))
                                Text(section.tile, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }
    }
    item(key = "preview") { BigButton("Preview changes", ready, onPreview) }
}
