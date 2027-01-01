package com.delyk.contactcopy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.core.Kind

/**
 * Answers differences a kind at a time. [waiting] is how many of each kind have no answer yet. Nothing is
 * answered until confirmed, when [onAnswer] gets true for each kind to keep from Gmail and false for each to
 * take from the original. Kinds not picked are left out.
 */
@Composable
internal fun AnswerAllDialog(
    waiting: List<Pair<Kind, Int>>,
    onAnswer: (Map<Kind, Boolean>) -> Unit,
    onDismiss: () -> Unit,
) {
    val picked = remember { mutableStateMapOf<Kind, Boolean>() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Answer all") },
        text = {
            // There can be more kinds than fit on the screen.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Answers you have already given stay as they are.", style = MaterialTheme.typography.bodySmall)
                waiting.forEach { (kind, count) ->
                    Column {
                        Text("${title(kind)} ($count)", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Use original" to false, "Keep Gmail's" to true).forEach { (label, keepMine) ->
                                FilterChip(
                                    selected = picked[kind] == keepMine,
                                    // Tapping the picked one again leaves this kind unanswered.
                                    onClick = {
                                        if (picked[kind] == keepMine) picked.remove(kind) else picked[kind] = keepMine
                                    },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onAnswer(picked.toMap()) }, enabled = picked.isNotEmpty()) { Text("Answer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
