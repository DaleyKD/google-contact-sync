package com.delyk.contactcopy.contacts

import android.Manifest
import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.provider.ContactsContract
import android.provider.ContactsContract.RawContacts
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream

private const val TYPE = "com.delyk.contactcopy.test"

/** Two invented accounts and the contacts in them. */
class FakeContacts {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    val resolver = context.contentResolver
    private val accounts = AccountManager.get(context)

    val source = AccountRef("work@fake.test", TYPE)
    val target = AccountRef("home@fake.test", TYPE)

    fun create() {
        // These tests add and delete contacts. Never on a real phone.
        check(Build.HARDWARE == "ranchu") { "Contact tests run only on the emulator" }
        listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS).forEach {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, it)
        }
        remove()
        listOf(source, target).forEach { accounts.addAccountExplicitly(Account(it.name, it.type), null, null) }
    }

    fun remove() {
        // Delete the rows now: removing an account only cleans them up later, which leaks into the next test.
        // Limited to the fake account type.
        listOf(RawContacts.CONTENT_URI, ContactsContract.Groups.CONTENT_URI).forEach { uri ->
            val asSync = uri.buildUpon()
                .appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
                .build()
            resolver.delete(asSync, "${RawContacts.ACCOUNT_TYPE}=?", arrayOf(TYPE))
        }
        accounts.getAccountsByType(TYPE).forEach { accounts.removeAccountExplicitly(it) }
    }

    /** Adds a contact with the given detail rows and returns its raw contact ID. */
    fun add(
        account: AccountRef,
        vararg rows: Pair<String, Map<String, Any>>,
        sourceId: String? = null,
        starred: Boolean = false,
        dataSet: String? = null,
    ): Long {
        val operations = arrayListOf(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_NAME, account.name)
                .withValue(RawContacts.ACCOUNT_TYPE, account.type)
                .withValue(RawContacts.SOURCE_ID, sourceId)
                .withValue(RawContacts.DATA_SET, dataSet)
                .withValue(RawContacts.STARRED, if (starred) 1 else 0)
                .build(),
        )
        rows.forEach { (mimeType, columns) ->
            val values = ContentValues()
            columns.forEach { (column, value) ->
                when (value) {
                    is Int -> values.put(column, value)
                    is Long -> values.put(column, value)
                    is ByteArray -> values.put(column, value)
                    else -> values.put(column, value.toString())
                }
            }
            operations += ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                .withValue(ContactsContract.Data.MIMETYPE, mimeType)
                .withValues(values)
                .build()
        }
        return ContentUris.parseId(resolver.applyBatch(ContactsContract.AUTHORITY, operations).first().uri!!)
    }

    /** Adds a label (group) and returns its ID. */
    fun addGroup(account: AccountRef, title: String, systemId: String? = null): Long {
        val values = ContentValues().apply {
            put(ContactsContract.Groups.ACCOUNT_NAME, account.name)
            put(ContactsContract.Groups.ACCOUNT_TYPE, account.type)
            put(ContactsContract.Groups.TITLE, title)
            put(ContactsContract.Groups.SYSTEM_ID, systemId)
        }
        return ContentUris.parseId(resolver.insert(ContactsContract.Groups.CONTENT_URI, values)!!)
    }

    /** A small picture of one color. */
    fun picture(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
