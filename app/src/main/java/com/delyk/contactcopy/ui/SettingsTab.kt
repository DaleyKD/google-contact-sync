package com.delyk.contactcopy.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.contacts.AccountRef
import com.delyk.contactcopy.nightly.lastRun
import com.delyk.contactcopy.nightly.scheduled
import com.delyk.contactcopy.nightly.turnOff
import com.delyk.contactcopy.nightly.turnOn

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Settings(model: CopyViewModel) {
    val state = model.state
    // Which end is being chosen, and whether the sheet for it is open.
    var choosing by rememberSaveable { mutableStateOf("From") }
    var sheetOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun open(end: String) {
        // Picks up an account added since the app started.
        model.loadAccounts()
        choosing = end
        sheetOpen = true
    }

    Column {
        Text(
            "Accounts",
            Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            AccountLine("From", state.source, !state.busy) { open("From") }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            AccountLine("To", state.target, !state.busy) { open("To") }
        }
        Text(
            "The From account is only read. Nothing in it is changed.",
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SortSetting(state.sortBy, model::sortBy)
        NightlySetting(state)
        About()
    }

    if (sheetOpen) {
        val chosen = if (choosing == "From") state.source else state.target
        val otherEnd = if (choosing == "From") state.target else state.source
        ModalBottomSheet(onDismissRequest = { sheetOpen = false }) {
            Text(
                "Copy ${choosing.lowercase()}",
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            offered(state.accounts).forEach { account ->
                // Copying an account onto itself isn't allowed.
                val taken = account == otherEnd
                ListItem(
                    modifier = Modifier.padding(horizontal = 8.dp).clickable(enabled = !taken) {
                        sheetOpen = false
                        choose(model, choosing, account)
                    }.alpha(if (taken) 0.4f else 1f),
                    leadingContent = { Avatar(account.name) },
                    supportingContent = {
                        val other = if (choosing == "From") "To" else "From"
                        Text(if (taken) "Chosen as $other" else if (account.type == "com.google") "Google" else account.type)
                    },
                    trailingContent = if (account == chosen) {
                        { Text("\u2713", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleLarge) }
                    } else null,
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                ) { Text(account.name) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ListItem(
                modifier = Modifier.padding(horizontal = 8.dp).clickable {
                    sheetOpen = false
                    context.startActivity(
                        Intent(SystemSettings.ACTION_ADD_ACCOUNT)
                            .putExtra(SystemSettings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google")),
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { Text("Add account") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SortSetting(chosen: SortBy, onChoose: (SortBy) -> Unit) {
    Text(
        "Sort contacts by",
        Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp).selectableGroup()) {
        SortBy.entries.forEach { order ->
            ListItem(
                modifier = Modifier.selectable(selected = order == chosen, role = Role.RadioButton) { onChoose(order) },
                leadingContent = { RadioButton(selected = order == chosen, onClick = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { Text(order.title) }
        }
    }
}

@Composable
private fun NightlySetting(state: ScreenState) {
    val context = LocalContext.current
    // Read again when an account changes, because that turns the run off.
    var on by remember(state.source, state.target) { mutableStateOf(scheduled(context) != null) }
    var silenced by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { silenced = !it }

    Text(
        "Nightly copy",
        Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val enabled = state.source != null && state.target != null
        ListItem(
            modifier = Modifier.toggleable(value = on, enabled = enabled, role = Role.Switch) { wanted ->
                if (wanted) {
                    turnOn(context)
                    ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    turnOff(context)
                }
                on = wanted
            },
            supportingContent = { Text("While charging and idle") },
            trailingContent = { Switch(checked = on, onCheckedChange = null, enabled = enabled) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        ) { Text("Copy every night") }
    }
    val notes = listOfNotNull(
        "Adds and updates only. Deletions and decisions wait for you. Contacts you untick by hand are not " +
            "remembered, so this copies them too.",
        "Notifications are off, so results only show here.".takeIf { silenced },
        lastRun(context)?.let { "Last run: $it" },
    )
    Text(
        notes.joinToString("\n\n"),
        Modifier.padding(16.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun choose(model: CopyViewModel, end: String, account: AccountRef) {
    if (end == "From") model.chooseSource(account) else model.chooseTarget(account)
}

@Composable
private fun AccountLine(title: String, account: AccountRef?, enabled: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        overlineContent = { Text(title) },
        trailingContent = { Text("\u25BE") },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(account?.name ?: "Choose account") }
}
