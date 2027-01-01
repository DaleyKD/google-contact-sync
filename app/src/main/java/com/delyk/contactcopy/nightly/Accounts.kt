package com.delyk.contactcopy.nightly

import android.accounts.AccountManager
import android.content.Context
import com.delyk.contactcopy.contacts.AccountRef
import com.delyk.contactcopy.contacts.ContactsReader
import com.delyk.contactcopy.ui.everyAccount

/** The account chosen as "source" or "target". */
fun savedAccount(context: Context, key: String): AccountRef? =
    context.getSharedPreferences("accounts", Context.MODE_PRIVATE).getString(key, null)
        ?.split('|', limit = 2)?.let { (type, name) -> AccountRef(name, type) }

fun accountsOnPhone(context: Context): List<AccountRef> {
    // Being allowed to read contacts also lets the app see the accounts that hold them, even empty ones.
    val google = AccountManager.get(context).getAccountsByType("com.google").map { it.name }
    return everyAccount(ContactsReader(context.contentResolver).accounts(), google)
}
