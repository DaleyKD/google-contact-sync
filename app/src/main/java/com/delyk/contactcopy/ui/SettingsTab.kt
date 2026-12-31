package com.delyk.contactcopy.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.contacts.AccountRef

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Settings(model: CopyViewModel) {
    val state = model.state
    // Which end is being chosen, if the sheet is open.
    var choosing by remember { mutableStateOf<String?>(null) }

    Column {
        Text(
            "Accounts",
            Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            AccountLine("From", state.source, !state.busy) { choosing = "From" }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            AccountLine("To", state.target, !state.busy) { choosing = "To" }
        }
        Text(
            "The From account is only read. Accounts appear here once they hold a contact.",
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    choosing?.let { end ->
        ModalBottomSheet(onDismissRequest = { choosing = null }) {
            Text("Copy ${end.lowercase()}", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
            state.accounts.forEach { account ->
                ListItem(
                    modifier = Modifier.clickable {
                        choosing = null
                        if (end == "From") model.chooseSource(account) else model.chooseTarget(account)
                    },
                    leadingContent = { Avatar(account.name) },
                    headlineContent = { Text(account.name) },
                    supportingContent = { Text(account.type) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun AccountLine(title: String, account: AccountRef?, enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        overlineContent = { Text(title) },
        headlineContent = { Text(account?.name ?: "Choose account") },
        trailingContent = { Text("\u25BE") },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
