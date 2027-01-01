package com.delyk.contactcopy.ui

import android.accounts.AccountManager
import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.delyk.contactcopy.contacts.AccountRef
import com.delyk.contactcopy.contacts.ApplyResult
import com.delyk.contactcopy.contacts.Choices
import com.delyk.contactcopy.contacts.ContactsReader
import com.delyk.contactcopy.contacts.Copier
import com.delyk.contactcopy.contacts.MatchStore
import com.delyk.contactcopy.contacts.Preview
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ScreenState(
    val accounts: List<AccountRef> = emptyList(),
    val source: AccountRef? = null,
    val target: AccountRef? = null,
    val preview: Preview? = null,
    val choices: Choices = Choices(),
    val busy: Boolean = false,
    val message: String? = null,
)

class CopyViewModel(application: Application) : AndroidViewModel(application) {
    var state by mutableStateOf(ScreenState())
        private set

    /** How far an apply has got, or null when none is writing. */
    var progress by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    private val resolver = application.contentResolver
    private val store = MatchStore(File(application.filesDir, "matches.json"))
    private val settings = application.getSharedPreferences("accounts", Context.MODE_PRIVATE)

    fun loadAccounts() = work {
        // Being allowed to read contacts also lets the app see the accounts that hold them, even empty ones.
        val google = AccountManager.get(getApplication<Application>()).getAccountsByType("com.google").map { it.name }
        val accounts = everyAccount(ContactsReader(resolver).accounts(), google)
        // A chosen account need not hold a contact yet.
        fun saved(key: String) = settings.getString(key, null)?.split('|', limit = 2)?.let { (type, name) -> AccountRef(name, type) }
        state.copy(accounts = accounts, source = state.source ?: saved("source"), target = state.target ?: saved("target"))
    }

    fun chooseSource(account: AccountRef) = choose("source", account) { it.copy(source = account) }

    fun chooseTarget(account: AccountRef) = choose("target", account) { it.copy(target = account) }

    fun change(choices: Choices) {
        state = state.copy(choices = choices)
    }

    fun preview() = work {
        state.copy(preview = copier().preview(), choices = Choices())
    }

    fun apply() = work {
        val preview = checkNotNull(state.preview)
        val copier = copier()
        val result = try {
            copier.apply(preview, state.choices) { done, total -> progress = done to total }
        } finally {
            progress = null
        }
        when (result) {
            // Show what is left, so that a second run is visibly empty.
            ApplyResult.Done -> state.copy(preview = copier.preview(), choices = Choices(), message = "Applied.")
            is ApplyResult.Stale -> state.copy(
                preview = result.preview,
                choices = Choices(),
                message = "Contacts changed since the preview. Nothing was written. Check the new preview.",
            )
        }
    }

    private fun choose(key: String, account: AccountRef, update: (ScreenState) -> ScreenState) {
        settings.edit().putString(key, "${account.type}|${account.name}").apply()
        state = update(state).copy(preview = null, choices = Choices(), message = null)
    }

    private fun copier() = Copier(resolver, store, checkNotNull(state.source), checkNotNull(state.target))

    /** Runs [block] off the main thread, one at a time. */
    private fun work(block: () -> ScreenState) {
        if (state.busy) return
        state = state.copy(busy = true, message = null)
        viewModelScope.launch {
            state = try {
                withContext(Dispatchers.IO) { block() }.copy(busy = false)
            } catch (e: Exception) {
                // The preview may no longer be true, so make the user ask for a new one.
                state.copy(busy = false, preview = null, message = "Something went wrong: ${e.message}")
            }
        }
    }
}
