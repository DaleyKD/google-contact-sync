package com.delyk.contactcopy.contacts

import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.Data
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContactsWriterTest {
    private val fake = FakeContacts()
    private val reader by lazy { ContactsReader(fake.resolver) }
    private val writer by lazy { ContactsWriter(fake.resolver, fake.target) }

    @Before fun setUp() = fake.create()

    @After fun tearDown() = fake.remove()

    private fun parts(vararg values: String) = values.joinToString(SEPARATOR.toString())

    private val name = Field(Kind.NAME, parts("", "Ada", "", "Example", "", "", "", ""))
    private val phone = Field(Kind.PHONE, "512-555-0101", "#2")
    private val everything = listOf(
        name,
        phone,
        Field(Kind.EMAIL, "ada@example.com", "Lab"),
        Field(Kind.NICKNAME, "Ace"),
        Field(Kind.NOTE, "Likes tea"),
        Field(Kind.WEBSITE, "https://example.com", "#1"),
        Field(Kind.RELATION, "Bob Sample", "#14"),
        Field(Kind.EVENT, "1990-12-10", "#3"),
        Field(Kind.ORGANIZATION, parts("Analytical", "Engineer", "", ""), "#1"),
        Field(Kind.ADDRESS, parts("1 Test Way", "", "", "Austin", "TX", "78701", ""), "#1"),
        Field(Kind.CHAT, "ada_chat", "#7/"),
        Field(Kind.CHAT, "ada@sip.example.com", "sip"),
        Field(Kind.CUSTOM, "42", "Locker"),
        Field(Kind.LABEL, "Friends"),
        Field(Kind.STAR, "yes"),
    )

    private fun fieldsOf(account: AccountRef) = reader.read(account).single().record.fields

    private fun assertSameFields(expected: List<Field>, actual: List<Field>) =
        assertEquals(expected.map(Field::toString).sorted(), actual.map(Field::toString).sorted())

    private fun rowsOf(rawContactId: Long, mimeType: String): List<String> =
        fake.resolver.query(
            Data.CONTENT_URI, arrayOf(Data.DATA1),
            "${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?", arrayOf("$rawContactId", mimeType), null,
        )!!.use { cursor -> generateSequence { if (cursor.moveToNext()) cursor.getString(0) else null }.toList() }

    @Test
    fun whatIsWrittenReadsBackTheSame() {
        writer.create(everything)

        assertSameFields(everything, fieldsOf(fake.target))
    }

    @Test
    fun aNewContactJoinsMyContacts() {
        // Without this, Google files the contact under "Other contacts".
        val myContacts = fake.addGroup(fake.target, "My Contacts", systemId = "Contacts")

        val id = writer.create(listOf(name))

        assertEquals(listOf("$myContacts"), rowsOf(id, GroupMembership.CONTENT_ITEM_TYPE))
    }

    @Test
    fun updatesAddRemoveAndReplaceOnlyWhatTheyName() {
        val id = writer.create(listOf(name, phone, Field(Kind.NICKNAME, "Ace"), Field(Kind.LABEL, "Friends")))
        val mine = Field(Kind.PHONE, "737-555-0199", "#2")
        writer.update(id, listOf(Change.Add(mine)))
        val email = Field(Kind.EMAIL, "ada@example.com", "#1")

        writer.update(
            id,
            listOf(
                Change.Remove(phone),
                Change.Remove(Field(Kind.LABEL, "Friends")),
                Change.Replace(Field(Kind.NICKNAME, "Ace"), Field(Kind.NICKNAME, "Countess")),
                Change.Add(email),
                Change.Add(Field(Kind.STAR, "yes")),
            ),
        )

        assertSameFields(
            listOf(name, mine, email, Field(Kind.NICKNAME, "Countess"), Field(Kind.STAR, "yes")),
            fieldsOf(fake.target),
        )
    }

    @Test
    fun updatesLeaveDetailsTheAppDoesNotCopy() {
        val id = fake.add(fake.target, "vnd.example/mystery" to mapOf("data1" to "keep me"))

        writer.update(id, listOf(Change.Add(Field(Kind.NOTE, "hello"))))

        assertEquals(listOf("keep me"), rowsOf(id, "vnd.example/mystery"))
        assertEquals(listOf("hello"), rowsOf(id, Note.CONTENT_ITEM_TYPE))
    }

    @Test
    fun deleteRemovesTheContact() {
        val id = writer.create(listOf(name))
        assertEquals(listOf(id), reader.read(fake.target).map { it.rawContactId })

        writer.delete(id)

        assertTrue(reader.read(fake.target).isEmpty())
    }

    @Test
    fun refusesToTouchAnotherAccount() {
        val original = fake.add(fake.source, Note.CONTENT_ITEM_TYPE to mapOf(Note.NOTE to "original"))

        assertThrows(IllegalStateException::class.java) { writer.delete(original) }
        assertThrows(IllegalStateException::class.java) {
            writer.update(original, listOf(Change.Add(phone), Change.Add(Field(Kind.STAR, "yes"))))
        }

        assertSameFields(listOf(Field(Kind.NOTE, "original")), fieldsOf(fake.source))
    }

    @Test
    fun refusesAnUnresolvedConflict() {
        val id = writer.create(listOf(name, phone))

        assertThrows(IllegalArgumentException::class.java) {
            writer.update(id, listOf(Change.Remove(phone), Change.Conflict(name, null)))
        }
        assertSameFields(listOf(name, phone), fieldsOf(fake.target))
    }
}
