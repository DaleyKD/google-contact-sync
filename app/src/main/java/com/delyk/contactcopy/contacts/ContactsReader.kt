package com.delyk.contactcopy.contacts

import android.content.ContentResolver
import android.content.ContentUris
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
import android.provider.ContactsContract.CommonDataKinds.Photo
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
import java.io.FileNotFoundException
import java.security.MessageDigest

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
        val rows = rows(inAccount, arguments).groupBy { it.getValue(Data.RAW_CONTACT_ID).toLong() }

        return query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID, RawContacts.SOURCE_ID, RawContacts.STARRED),
            "$inAccount AND ${RawContacts.DELETED}=0 AND ${RawContacts.DATA_SET} IS NULL",
            arguments,
        ) { cursor ->
            val id = cursor.getLong(cursor.getColumnIndexOrThrow(RawContacts._ID))
            val sourceId = cursor.getString(cursor.getColumnIndexOrThrow(RawContacts.SOURCE_ID))
            val starred = cursor.getInt(cursor.getColumnIndexOrThrow(RawContacts.STARRED)) != 0
            val own = rows[id].orEmpty()
            // Only contacts with a picture are asked for one.
            val picture = if (own.any { it[Data.MIMETYPE] == Photo.CONTENT_ITEM_TYPE }) photo(id) else null
            toContact(id, sourceId, starred, own, labels, picture)
        }
    }

    /** The contact's picture, or null if it has none. */
    fun photo(rawContactId: Long): ByteArray? {
        val full = Uri.withAppendedPath(
            ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawContactId),
            RawContacts.DisplayPhoto.CONTENT_DIRECTORY,
        )
        return try {
            resolver.openAssetFileDescriptor(full, "r")?.use { file -> file.createInputStream().use { it.readBytes() } }
        } catch (_: FileNotFoundException) {
            // No full-size picture on this phone: the small one is all there is.
            query(
                Data.CONTENT_URI,
                arrayOf(Photo.PHOTO),
                "${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?",
                arrayOf("$rawContactId", Photo.CONTENT_ITEM_TYPE),
            ) { it.getBlob(0) }.firstOrNull { it != null }
        }
    }

    internal fun rows(selection: String, arguments: Array<String>): List<Map<String, String>> =
        query(Data.CONTENT_URI, null, selection, arguments) { cursor ->
            cursor.columnNames.indices
                .filter { cursor.getType(it) != Cursor.FIELD_TYPE_BLOB }
                .associate { cursor.getColumnName(it) to cursor.getString(it).orEmpty() }
        }

    /** The labels the user made, by ID. System groups such as "My Contacts" are not labels. */
    internal fun labels(selection: String, arguments: Array<String>): Map<String, String> =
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

internal const val GOOGLE_CUSTOM_FIELD = "vnd.com.google.cursor.item/contact_user_defined_field"
internal const val GOOGLE_FILE_AS = "vnd.com.google.cursor.item/contact_file_as"
internal const val GOOGLE_MISC = "vnd.com.google.cursor.item/contact_misc"

/** Google doesn't document these, so every text column is carried across as it is. data15 holds binary data. */
internal val MISC_COLUMNS = (1..14).map { "data$it" }.toTypedArray()
private const val IDENTITY = "vnd.android.cursor.item/identity"

internal val NAME_COLUMNS = arrayOf(
    StructuredName.PREFIX, StructuredName.GIVEN_NAME, StructuredName.MIDDLE_NAME,
    StructuredName.FAMILY_NAME, StructuredName.SUFFIX, StructuredName.PHONETIC_GIVEN_NAME,
    StructuredName.PHONETIC_MIDDLE_NAME, StructuredName.PHONETIC_FAMILY_NAME,
)
internal val ORGANIZATION_COLUMNS = arrayOf(
    Organization.COMPANY, Organization.TITLE, Organization.DEPARTMENT, Organization.JOB_DESCRIPTION,
)
internal val ADDRESS_COLUMNS = arrayOf(
    StructuredPostal.STREET, StructuredPostal.POBOX, StructuredPostal.NEIGHBORHOOD, StructuredPostal.CITY,
    StructuredPostal.REGION, StructuredPostal.POSTCODE, StructuredPostal.COUNTRY,
)

// Android has retired chat and internet-call fields, but contacts still hold them, so they are still copied.
@Suppress("DEPRECATION")
private val KNOWN_MIME_TYPES = setOf(
    StructuredName.CONTENT_ITEM_TYPE, Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE,
    Nickname.CONTENT_ITEM_TYPE, Note.CONTENT_ITEM_TYPE, Website.CONTENT_ITEM_TYPE, Relation.CONTENT_ITEM_TYPE,
    Event.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE, StructuredPostal.CONTENT_ITEM_TYPE,
    Im.CONTENT_ITEM_TYPE, SipAddress.CONTENT_ITEM_TYPE, GOOGLE_CUSTOM_FIELD, GOOGLE_FILE_AS, GOOGLE_MISC,
    GroupMembership.CONTENT_ITEM_TYPE, Photo.CONTENT_ITEM_TYPE,
)

/** Stands for a picture wherever details are compared or remembered. */
internal fun fingerprint(picture: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(picture).joinToString("") { "%02x".format(it) }

/** The detail one data row holds, or null if it holds none that is copied. [labels] maps group ID to title. */
@Suppress("DEPRECATION")
internal fun fieldOf(row: Map<String, String>, labels: Map<String, String>): Field? {
    fun column(name: String) = row[name].orEmpty()

    fun field(kind: Kind, vararg columns: String, label: String = ""): Field? {
        val parts = columns.map(::column)
        return if (parts.all { it.isBlank() }) null else Field(kind, parts.joinToString(SEPARATOR.toString()), label)
    }

    // Every kind of row keeps its type in data2, with the text of a custom type in data3.
    fun typeLabel() = when (val type = column(Data.DATA2)) {
        "0" -> column(Data.DATA3)
        "" -> ""
        else -> "#$type"
    }

    return when (column(Data.MIMETYPE)) {
        StructuredName.CONTENT_ITEM_TYPE -> field(Kind.NAME, *NAME_COLUMNS)
        Phone.CONTENT_ITEM_TYPE -> field(Kind.PHONE, Phone.NUMBER, label = typeLabel())
        Email.CONTENT_ITEM_TYPE -> field(Kind.EMAIL, Email.ADDRESS, label = typeLabel())
        Nickname.CONTENT_ITEM_TYPE -> field(Kind.NICKNAME, Nickname.NAME)
        Note.CONTENT_ITEM_TYPE -> field(Kind.NOTE, Note.NOTE)
        Website.CONTENT_ITEM_TYPE -> field(Kind.WEBSITE, Website.URL, label = typeLabel())
        Relation.CONTENT_ITEM_TYPE -> field(Kind.RELATION, Relation.NAME, label = typeLabel())
        Event.CONTENT_ITEM_TYPE -> field(Kind.EVENT, Event.START_DATE, label = typeLabel())
        Organization.CONTENT_ITEM_TYPE -> field(Kind.ORGANIZATION, *ORGANIZATION_COLUMNS, label = typeLabel())
        StructuredPostal.CONTENT_ITEM_TYPE ->
            field(Kind.ADDRESS, *ADDRESS_COLUMNS, label = typeLabel())
                ?: field(Kind.ADDRESS, StructuredPostal.FORMATTED_ADDRESS, label = typeLabel())
        Im.CONTENT_ITEM_TYPE ->
            field(Kind.CHAT, Im.DATA, label = "#${column(Im.PROTOCOL)}/${column(Im.CUSTOM_PROTOCOL)}")
        SipAddress.CONTENT_ITEM_TYPE -> field(Kind.CHAT, SipAddress.SIP_ADDRESS, label = "sip")
        GOOGLE_FILE_AS -> field(Kind.FILE_AS, Data.DATA1)
        GOOGLE_MISC -> field(Kind.GOOGLE_EXTRA, *MISC_COLUMNS)
        GOOGLE_CUSTOM_FIELD -> field(Kind.CUSTOM, Data.DATA2, label = column(Data.DATA1))
        GroupMembership.CONTENT_ITEM_TYPE ->
            labels[column(GroupMembership.GROUP_ROW_ID)]?.let { Field(Kind.LABEL, it) }
        else -> null
    }
}

private fun toContact(
    id: Long,
    sourceId: String?,
    starred: Boolean,
    rows: List<Map<String, String>>,
    labels: Map<String, String>,
    picture: ByteArray?,
): ReadContact {
    val fields = mutableListOf<Field>()
    val unsupported = mutableSetOf<String>()
    var displayName = ""
    var company = ""

    for (row in rows) {
        fun column(name: String) = row[name].orEmpty()
        when (val mimeType = column(Data.MIMETYPE)) {
            StructuredName.CONTENT_ITEM_TYPE -> displayName = column(StructuredName.DISPLAY_NAME)
            Organization.CONTENT_ITEM_TYPE -> company = column(Organization.COMPANY)
            IDENTITY -> Unit
            !in KNOWN_MIME_TYPES -> unsupported += mimeType
        }
        fieldOf(row, labels)?.let { fields += it }
    }
    if (starred) fields += Field(Kind.STAR, "yes")
    picture?.let { fields += Field(Kind.PHOTO, fingerprint(it)) }

    val contact = Contact(
        id = sourceId ?: "local:$id",
        name = displayName.ifBlank { company },
        emails = fields.filter { it.kind == Kind.EMAIL }.map { it.value },
        phones = fields.filter { it.kind == Kind.PHONE }.map { it.value },
    )
    return ReadContact(id, sourceId, Record(contact, fields), unsupported)
}
