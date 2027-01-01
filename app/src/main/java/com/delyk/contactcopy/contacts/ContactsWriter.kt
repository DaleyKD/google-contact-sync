package com.delyk.contactcopy.contacts

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.provider.ContactsContract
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
import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind

/** The only code that writes contacts, and only in the [target] account. */
class ContactsWriter(private val resolver: ContentResolver, private val target: AccountRef) {
    private val reader = ContactsReader(resolver)
    private val inAccount = "${RawContacts.ACCOUNT_NAME}=? AND ${RawContacts.ACCOUNT_TYPE}=?"
    private val account = arrayOf(target.name, target.type)

    /** Creates a contact and returns its raw contact ID. */
    fun create(fields: List<Field>, photo: ByteArray? = null): Long {
        val operations = arrayListOf(
            ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                .withValue(RawContacts.ACCOUNT_NAME, target.name)
                .withValue(RawContacts.ACCOUNT_TYPE, target.type)
                .withValue(RawContacts.STARRED, if (fields.any { it.kind == Kind.STAR }) 1 else 0)
                .build(),
        )
        fun insert(values: ContentValues) {
            operations += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValueBackReference(Data.RAW_CONTACT_ID, 0)
                .withValues(values)
                .build()
        }
        fields.filter { it.kind != Kind.STAR }.forEach { insert(valuesOf(it, photo)) }
        // Google files a contact outside "My Contacts" under "Other contacts".
        myContacts()?.let { insert(membership(it)) }

        val results = resolver.applyBatch(ContactsContract.AUTHORITY, operations)
        return ContentUris.parseId(results.first().uri!!)
    }

    /** Applies changes to one contact, all or nothing. Conflicts must be settled first. */
    fun update(rawContactId: Long, changes: List<Change>, photo: ByteArray? = null) {
        require(changes.none { it is Change.Conflict }) { "Unresolved conflict" }
        checkInTarget(rawContactId)

        val labels = reader.labels(inAccount, account)
        val rows = reader.rows("${Data.RAW_CONTACT_ID}=?", arrayOf("$rawContactId")).toMutableList()
        val operations = arrayListOf<ContentProviderOperation>()

        fun setStar(on: Boolean) {
            operations += ContentProviderOperation.newUpdate(rawContactUri(rawContactId))
                .withValue(RawContacts.STARRED, if (on) 1 else 0)
                .build()
        }

        fun add(field: Field) {
            if (field.kind == Kind.STAR) return setStar(true)
            operations += ContentProviderOperation.newInsert(Data.CONTENT_URI)
                .withValue(Data.RAW_CONTACT_ID, rawContactId)
                .withValues(valuesOf(field, photo))
                .build()
        }

        fun remove(field: Field) {
            if (field.kind == Kind.STAR) return setStar(false)
            // A detail that is already gone needs nothing done.
            // A contact shows one picture, so removing it takes every picture row.
            val found = if (field.kind == Kind.PHOTO) rows.filter { it[Data.MIMETYPE] == Photo.CONTENT_ITEM_TYPE }
            else listOfNotNull(rows.find { fieldOf(it, labels) == field })
            found.forEach { row ->
                rows -= row
                operations += ContentProviderOperation
                    .newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, row.getValue(Data._ID).toLong()))
                    .build()
            }
        }

        for (change in changes) {
            when (change) {
                is Change.Add -> add(change.field)
                is Change.Remove -> remove(change.field)
                is Change.Replace -> {
                    remove(change.old)
                    add(change.new)
                }
                is Change.Conflict -> error("Checked above")
            }
        }
        resolver.applyBatch(ContactsContract.AUTHORITY, operations)
    }

    fun delete(rawContactId: Long) {
        checkInTarget(rawContactId)
        resolver.delete(rawContactUri(rawContactId), null, null)
    }

    private fun rawContactUri(id: Long) = ContentUris.withAppendedId(RawContacts.CONTENT_URI, id)

    private fun checkInTarget(rawContactId: Long) {
        val found = resolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID),
            "${RawContacts._ID}=? AND $inAccount AND ${RawContacts.DELETED}=0",
            arrayOf("$rawContactId", *account),
            null,
        )?.use { it.count } ?: 0
        check(found == 1) { "Contact $rawContactId is not in the account being written to" }
    }

    private fun myContacts(): Long? =
        resolver.query(
            Groups.CONTENT_URI, arrayOf(Groups._ID),
            "$inAccount AND ${Groups.SYSTEM_ID}=? AND ${Groups.DELETED}=0",
            arrayOf(*account, "Contacts"), null,
        )?.use { if (it.moveToFirst()) it.getLong(0) else null }

    /** The ID of the label with this title, creating it if the account has none. */
    private fun labelId(title: String): Long {
        reader.labels(inAccount, account).entries.find { it.value == title }?.let { return it.key.toLong() }
        val values = ContentValues().apply {
            put(Groups.ACCOUNT_NAME, target.name)
            put(Groups.ACCOUNT_TYPE, target.type)
            put(Groups.TITLE, title)
        }
        return ContentUris.parseId(resolver.insert(Groups.CONTENT_URI, values)!!)
    }

    private fun membership(groupId: Long) = ContentValues().apply {
        put(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE)
        put(GroupMembership.GROUP_ROW_ID, groupId)
    }

    /** The data row for a detail: the reverse of [fieldOf]. */
    // Android has retired chat and internet-call fields, but contacts still hold them, so they are still copied.
    @Suppress("DEPRECATION")
    private fun valuesOf(field: Field, photo: ByteArray?): ContentValues {
        if (field.kind == Kind.LABEL) return membership(labelId(field.value))

        val values = ContentValues()
        fun mimeType(type: String) = values.put(Data.MIMETYPE, type)
        fun put(columns: Array<String>) {
            columns.zip(field.value.split(SEPARATOR)).forEach { (column, part) ->
                if (part.isNotEmpty()) values.put(column, part)
            }
        }

        fun simple(type: String, column: String) {
            mimeType(type)
            values.put(column, field.value)
        }

        fun typed(type: String, column: String? = null) {
            if (column != null) simple(type, column) else mimeType(type)
            when {
                field.label.startsWith("#") -> values.put(Data.DATA2, field.label.drop(1).toInt())
                field.label.isNotEmpty() -> {
                    values.put(Data.DATA2, 0)
                    values.put(Data.DATA3, field.label)
                }
            }
        }

        when (field.kind) {
            Kind.NAME -> {
                mimeType(StructuredName.CONTENT_ITEM_TYPE)
                put(NAME_COLUMNS)
            }
            Kind.PHONE -> typed(Phone.CONTENT_ITEM_TYPE, Phone.NUMBER)
            Kind.EMAIL -> typed(Email.CONTENT_ITEM_TYPE, Email.ADDRESS)
            Kind.NICKNAME -> simple(Nickname.CONTENT_ITEM_TYPE, Nickname.NAME)
            Kind.NOTE -> simple(Note.CONTENT_ITEM_TYPE, Note.NOTE)
            Kind.WEBSITE -> typed(Website.CONTENT_ITEM_TYPE, Website.URL)
            Kind.RELATION -> typed(Relation.CONTENT_ITEM_TYPE, Relation.NAME)
            Kind.EVENT -> typed(Event.CONTENT_ITEM_TYPE, Event.START_DATE)
            Kind.ORGANIZATION -> {
                typed(Organization.CONTENT_ITEM_TYPE)
                put(ORGANIZATION_COLUMNS)
            }
            Kind.ADDRESS -> {
                typed(StructuredPostal.CONTENT_ITEM_TYPE)
                // One part means only the formatted address was known.
                if (SEPARATOR in field.value) put(ADDRESS_COLUMNS)
                else values.put(StructuredPostal.FORMATTED_ADDRESS, field.value)
            }
            Kind.CHAT ->
                if (field.label == "sip") simple(SipAddress.CONTENT_ITEM_TYPE, SipAddress.SIP_ADDRESS)
                else {
                    simple(Im.CONTENT_ITEM_TYPE, Im.DATA)
                    val (protocol, custom) = field.label.removePrefix("#").split('/', limit = 2)
                    if (protocol.isNotEmpty()) values.put(Im.PROTOCOL, protocol)
                    if (custom.isNotEmpty()) values.put(Im.CUSTOM_PROTOCOL, custom)
                }
            Kind.FILE_AS -> simple(GOOGLE_FILE_AS, Data.DATA1)
            Kind.GOOGLE_EXTRA -> {
                mimeType(GOOGLE_MISC)
                put(MISC_COLUMNS)
            }
            Kind.CUSTOM -> {
                simple(GOOGLE_CUSTOM_FIELD, Data.DATA2)
                values.put(Data.DATA1, field.label)
            }
            Kind.PHOTO -> {
                mimeType(Photo.CONTENT_ITEM_TYPE)
                values.put(Photo.PHOTO, requireNotNull(photo) { "The picture is missing" })
            }
            Kind.LABEL, Kind.STAR -> error("Handled separately")
        }
        return values
    }
}
