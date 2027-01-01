package com.delyk.contactcopy.ui

import android.accounts.Account
import android.accounts.AccountManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.contacts.AccountRef

@Composable
internal fun Settings(model: CopyViewModel) {
    val state = model.state
    // Which end the phone's account picker is open for.
    var choosing by rememberSaveable { mutableStateOf("From") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val name = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME) ?: return@rememberLauncherForActivityResult
        val type = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_TYPE) ?: return@rememberLauncherForActivityResult
        val account = AccountRef(name, type)
        if (choosing == "From") model.chooseSource(account) else model.chooseTarget(account)
    }

    fun pick(end: String, current: AccountRef?) {
        choosing = end
        picker.launch(
            AccountManager.newChooseAccountIntent(
                current?.let { Account(it.name, it.type) }, null, pickerTypes(state.accounts).toTypedArray(),
                "Copy ${end.lowercase()}", null, null, null,
            ),
        )
    }

    Column {
        Text(
            "Accounts",
            Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            AccountLine("From", state.source, !state.busy) { pick("From", state.source) }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            AccountLine("To", state.target, !state.busy) { pick("To", state.target) }
        }
        Text(
            "The From account is only read. Nothing in it is changed.",
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
