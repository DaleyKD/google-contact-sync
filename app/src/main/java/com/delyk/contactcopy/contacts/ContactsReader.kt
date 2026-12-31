package com.delyk.contactcopy.contacts

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Im
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Relation
import android.provider.ContactsContract.CommonDataKinds.SipAddress
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import com.delyk.contactcopy.core.Contact
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import com.delyk.contactcopy.core.Record

/** An account that holds contacts on this phone. */
data class AccountRef(val name: String, val type: String)

/** One raw contact. [sourceId] is the account's own ID for it, absent until it has synced. */
data class ReadContact(
    val rawContactId: Long,
    val sourceId: String?,
    val record: Record,
    val unsupported: Set<String> = emptySet(),
)

/** Separates the parts of a detail that has several, such as a name or an address. */
const val SEPARATOR = '\u001F'

/** Reads contacts. Never writes. */
class ContactsReader(private val resolver: ContentResolver) {
    fun accounts(): List<AccountRef> =
        query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE),
            "${RawContacts.DELETED}=0 AND ${RawContacts.ACCOUNT_NAME} IS NOT NULL",
        ) { AccountRef(it.text(RawContacts.ACCOUNT_NAME), it.text(RawContacts.ACCOUNT_TYPE)) }.distinct()

    /** The saved contacts of one account. */
    fun read(account: AccountRef): List<ReadContact> {
        val inAccount = "${RawContacts.ACCOUNT_NAME}=? AND ${RawContacts.ACCOUNT_TYPE}=?"
        val arguments = arrayOf(account.name, account.type)
        val labels = labels(inAccount, arguments)
        val rows = query(Data.CONTENT_URI, null, inAccount, arguments) { cursor ->
            cursor.columnNames.indices
                .filter { cursor.getType(it) != Cursor.FIELD_TYPE_BLOB }
                .associate { cursor.getColumnName(it) to cursor.getString(it).orEmpty() }
        }.groupBy { it.getValue(Data.RAW_CONTACT_ID).toLong() }

        return query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID, RawContacts.SOURCE_ID, RawContacts.STARRED),
            "$inAccount AND ${RawContacts.DELETED}=0 AND ${RawContacts.DATA_SET} IS NULL",
            arguments,
        ) { cursor ->
            val id = cursor.getLong(cursor.getColumnIndexOrThrow(RawContacts._ID))
            val sourceId = cursor.getString(cursor.getColumnIndexOrThrow(RawContacts.SOURCE_ID))
            val starred = cursor.getInt(cursor.getColumnIndexOrThrow(RawContacts.STARRED)) != 0
            toContact(id, sourceId, starred, rows[id].orEmpty(), labels)
        }
    }

    /** The labels the user made, by ID. System groups such as "My Contacts" are not labels. */
    private fun labels(selection: String, arguments: Array<String>): Map<String, String> =
        query(
            Groups.CONTENT_URI,
            arrayOf(Groups._ID, Groups.TITLE),
            "$selection AND ${Groups.DELETED}=0 AND ${Groups.SYSTEM_ID} IS NULL " +
                "AND ${Groups.AUTO_ADD}=0 AND ${Groups.FAVORITES}=0",
            arguments,
        ) { it.text(Groups._ID) to it.text(Groups.TITLE) }.toMap()

    private fun <T> query(
        uri: Uri,
        projection: Array<String>?,
        selection: String,
        arguments: Array<String>? = null,
        map: (Cursor) -> T,
    ): List<T> {
        // A failed query must not look like an empty account.
        val cursor = checkNotNull(resolver.query(uri, projection, selection, arguments, null)) { "Could not read $uri" }
        return cursor.use { generateSequence { if (it.moveToNext()) map(it) else null }.toList() }
    }

    private fun Cursor.text(column: String) = getString(getColumnIndexOrThrow(column)).orEmpty()
}

private const val GOOGLE_CUSTOM_FIELD = "vnd.com.google.cursor.item/contact_user_defined_field"
private const val IDENTITY = "vnd.android.cursor.item/identity"

private fun toContact(
    id: Long,
    sourceId: String?,
    starred: Boolean,
    rows: List<Map<String, String>>,
    labels: Map<String, String>,
): ReadContact {
    val fields = mutableListOf<Field>()
    val unsupported = mutableSetOf<String>()
    var displayName = ""
    var company = ""

    for (row in rows) {
        fun column(name: String) = row[name].orEmpty()

        fun add(kind: Kind, vararg columns: String, label: String = "") {
            val parts = columns.map(::column)
            if (parts.any { it.isNotBlank() }) fields += Field(kind, parts.joinToString(SEPARATOR.toString()), label)
        }

        // Every kind of row keeps its type in data2, with the text of a custom type in data3.
        fun typeLabel() = when (val type = column(Data.DATA2)) {
            "0" -> column(Data.DATA3)
            "" -> ""
            else -> "#$type"
        }

        when (val mimeType = column(Data.MIMETYPE)) {
            StructuredName.CONTENT_ITEM_TYPE -> {
                displayName = column(StructuredName.DISPLAY_NAME)
                add(
                    Kind.NAME,
                    StructuredName.PREFIX, StructuredName.GIVEN_NAME, StructuredName.MIDDLE_NAME,
                    StructuredName.FAMILY_NAME, StructuredName.SUFFIX, StructuredName.PHONETIC_GIVEN_NAME,
                    StructuredName.PHONETIC_MIDDLE_NAME, StructuredName.PHONETIC_FAMILY_NAME,
                )
            }
            Phone.CONTENT_ITEM_TYPE -> add(Kind.PHONE, Phone.NUMBER, label = typeLabel())
            Email.CONTENT_ITEM_TYPE -> add(Kind.EMAIL, Email.ADDRESS, label = typeLabel())
            Nickname.CONTENT_ITEM_TYPE -> add(Kind.NICKNAME, Nickname.NAME)
            Note.CONTENT_ITEM_TYPE -> add(Kind.NOTE, Note.NOTE)
            Website.CONTENT_ITEM_TYPE -> add(Kind.WEBSITE, Website.URL, label = typeLabel())
            Relation.CONTENT_ITEM_TYPE -> add(Kind.RELATION, Relation.NAME, label = typeLabel())
            Event.CONTENT_ITEM_TYPE -> add(Kind.EVENT, Event.START_DATE, label = typeLabel())
            Organization.CONTENT_ITEM_TYPE -> {
                company = column(Organization.COMPANY)
                add(
                    Kind.ORGANIZATION,
                    Organization.COMPANY, Organization.TITLE, Organization.DEPARTMENT, Organization.JOB_DESCRIPTION,
                    label = typeLabel(),
                )
            }
            StructuredPostal.CONTENT_ITEM_TYPE -> {
                val parts = arrayOf(
                    StructuredPostal.STREET, StructuredPostal.POBOX, StructuredPostal.NEIGHBORHOOD,
                    StructuredPostal.CITY, StructuredPostal.REGION, StructuredPostal.POSTCODE, StructuredPostal.COUNTRY,
                )
                if (parts.any { column(it).isNotBlank() }) add(Kind.ADDRESS, *parts, label = typeLabel())
                else add(Kind.ADDRESS, StructuredPostal.FORMATTED_ADDRESS, label = typeLabel())
            }
            Im.CONTENT_ITEM_TYPE ->
                add(Kind.CHAT, Im.DATA, label = "#${column(Im.PROTOCOL)}/${column(Im.CUSTOM_PROTOCOL)}")
            SipAddress.CONTENT_ITEM_TYPE -> add(Kind.CHAT, SipAddress.SIP_ADDRESS, label = "sip")
            GOOGLE_CUSTOM_FIELD -> add(Kind.CUSTOM, Data.DATA2, label = column(Data.DATA1))
            GroupMembership.CONTENT_ITEM_TYPE ->
                labels[column(GroupMembership.GROUP_ROW_ID)]?.let { fields += Field(Kind.LABEL, it) }
            IDENTITY -> Unit
            // Includes photos until they are built.
            else -> unsupported += mimeType
        }
    }
    if (starred) fields += Field(Kind.STAR, "yes")

    val contact = Contact(
        id = sourceId ?: "local:$id",
        name = displayName.ifBlank { company },
        emails = fields.filter { it.kind == Kind.EMAIL }.map { it.value },
        phones = fields.filter { it.kind == Kind.PHONE }.map { it.value },
    )
    return ReadContact(id, sourceId, Record(contact, fields), unsupported)
}
