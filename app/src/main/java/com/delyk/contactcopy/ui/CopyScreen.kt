package com.delyk.contactcopy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.delyk.contactcopy.R
import com.delyk.contactcopy.contacts.Choices

internal enum class Tab(val title: String, val icon: Int) {
    HOME("Home", R.drawable.ic_home),
    CHANGES("Changes", R.drawable.ic_changes),
    DECISIONS("Decisions", R.drawable.ic_decisions),
    SETTINGS("Settings", R.drawable.ic_settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CopyScreen(model: CopyViewModel) {
    val state = model.state
    // Worked out once per preview and choice, not on every redraw: there can be hundreds of rows.
    val rows = remember(state.preview, state.choices, state.sortBy) {
        state.preview?.let { rows(it, state.choices, state.sortBy) }.orEmpty()
    }
    val ready = !state.busy && state.source != null && state.target != null && state.source != state.target
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var query by rememberSaveable { mutableStateOf("") }
    var section by rememberSaveable { mutableStateOf<Section?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var answeringAll by remember { mutableStateOf(false) }
    val visible = filter(changeRows(rows), query, section?.takeIf { s -> changeRows(rows).any { it.section == s } })

    // The screen stays on while contacts are being read or written.
    val view = LocalView.current
    DisposableEffect(state.busy) {
        view.keepScreenOn = state.busy
        onDispose { view.keepScreenOn = false }
    }

    // Back returns to Home before it leaves the app.
    BackHandler(enabled = tab != Tab.HOME) { tab = Tab.HOME }

    fun preview() {
        section = null
        query = ""
        tab = Tab.CHANGES
        model.preview()
    }

    if (answeringAll) {
        AnswerAllDialog(
            differences(rows, state.choices),
            onAnswer = { picked ->
                answeringAll = false
                model.change(
                    picked.entries.fold(state.choices) { choices, (kind, keepMine) ->
                        choices.settleAll(rows, kind, keepMine)
                    },
                )
            },
            onDismiss = { answeringAll = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (tab == Tab.HOME) stringResource(R.string.app_name) else tab.title) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                actions = {
                    val onBar = MaterialTheme.colorScheme.onPrimary
                    if ((tab == Tab.CHANGES || tab == Tab.DECISIONS) && state.preview != null) {
                        TextButton(onClick = model::preview, enabled = ready) { Text("Refresh", color = onBar) }
                    }
                    val waiting = differences(rows, state.choices)
                    val answered = state.choices.useSource.isNotEmpty() || state.choices.keepMine.isNotEmpty()
                    val bulkAnswers = tab == Tab.DECISIONS && (waiting.isNotEmpty() || answered)
                    if (bulkAnswers || tab == Tab.CHANGES && visible.isNotEmpty()) {
                        TextButton(onClick = { menuOpen = true }, enabled = !state.busy) {
                            Text("\u22EE", color = onBar, style = MaterialTheme.typography.titleLarge)
                        }
                    }
                    if (bulkAnswers) {
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (waiting.isNotEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("Answer all\u2026") },
                                    onClick = {
                                        menuOpen = false
                                        answeringAll = true
                                    },
                                )
                            }
                            if (answered) {
                                DropdownMenuItem(
                                    text = { Text("Clear answers") },
                                    onClick = {
                                        menuOpen = false
                                        model.change(state.choices.clearAnswers())
                                    },
                                )
                            }
                        }
                    }
                    if (tab == Tab.CHANGES && visible.isNotEmpty()) {
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            val (all, none) = tickLabels(visible, changeRows(rows))
                            listOf(all to true, none to false).forEach { (title, ticked) ->
                                DropdownMenuItem(
                                    text = { Text(title) },
                                    onClick = {
                                        menuOpen = false
                                        model.change(state.choices.tickAll(visible, ticked))
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            Column {
                val progress = model.progress
                if (progress != null && progress.second > 0) {
                    LinearProgressIndicator(
                        progress = { progress.first.toFloat() / progress.second },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (state.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                if ((tab == Tab.CHANGES || tab == Tab.DECISIONS) && rows.isNotEmpty()) {
                    val count = pendingCount(rows, state.choices)
                    val label = progress?.let { "Applying ${it.first} of ${it.second}" } ?: applyLabel(count)
                    BigButton(label, ready && count > 0, model::apply)
                }
                NavigationBar {
                    Tab.entries.forEach { item ->
                        val badge = when (item) {
                            Tab.CHANGES -> changeRows(rows).size
                            Tab.DECISIONS -> unanswered(rows, state.choices)
                            else -> 0
                        }
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = {
                                BadgedBox(badge = { if (badge > 0) Badge { Text("$badge") } }) {
                                    Icon(painterResource(item.icon), contentDescription = null, Modifier.size(24.dp))
                                }
                            },
                            label = { Text(item.title) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            state.message?.let { message -> item(key = "message") { Banner(message) } }
            when (tab) {
                Tab.HOME -> home(
                    state, rows, ready,
                    onSettings = { tab = Tab.SETTINGS },
                    onOpen = { picked ->
                        section = picked.takeIf { it != Section.DECIDE }
                        query = ""
                        tab = if (picked == Section.DECIDE) Tab.DECISIONS else Tab.CHANGES
                    },
                    onPreview = ::preview,
                )
                Tab.CHANGES -> changes(
                    model, changeRows(rows), visible, query, section, ready,
                    onQuery = { query = it },
                    onSection = { section = it },
                )
                Tab.DECISIONS -> decisions(model, decisionRows(rows), ready)
                Tab.SETTINGS -> item(key = "settings") { Settings(model) }
            }
        }
    }
}
