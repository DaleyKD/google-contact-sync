package com.delyk.contactcopy.contacts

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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContactsReaderTest {
    private val fake = FakeContacts()
    private val reader by lazy { ContactsReader(fake.resolver) }

    @Before fun setUp() = fake.create()

    @After fun tearDown() = fake.remove()

    private fun name(given: String, family: String) = StructuredName.CONTENT_ITEM_TYPE to
        mapOf(StructuredName.GIVEN_NAME to given, StructuredName.FAMILY_NAME to family)

    private fun phone(number: String, type: Int = Phone.TYPE_MOBILE) =
        Phone.CONTENT_ITEM_TYPE to mapOf(Phone.NUMBER to number, Phone.TYPE to type)

    @Test
    fun listsTheAccountsThatHaveContacts() {
        fake.add(fake.source, name("Ada", "Example"))
        fake.add(fake.target, name("Bob", "Sample"))

        assertTrue(reader.accounts().containsAll(listOf(fake.source, fake.target)))
    }

    @Test
    fun readsOnlyTheChosenAccount() {
        fake.add(fake.source, name("Ada", "Example"), sourceId = "abc")
        fake.add(fake.target, name("Bob", "Sample"))

        val read = reader.read(fake.source)

        assertEquals(listOf("Ada Example"), read.map { it.record.contact.name })
        assertEquals("abc", read.single().sourceId)
    }

    @Test
    fun leavesOutDeletedContactsAndOtherDataSets() {
        val gone = fake.add(fake.source, name("Gone", "Person"))
        fake.resolver.delete(
            android.content.ContentUris.withAppendedId(android.provider.ContactsContract.RawContacts.CONTENT_URI, gone),
            null, null,
        )
        fake.add(fake.source, name("Extra", "Set"), dataSet = "other")

        assertEquals(emptyList<ReadContact>(), reader.read(fake.source))
    }

    @Test
    fun readsEveryKindOfDetail() {
        val friends = fake.addGroup(fake.source, "Friends")
        val system = fake.addGroup(fake.source, "My Contacts", systemId = "Contacts")
        fake.add(
            fake.source,
            name("Ada", "Example"),
            phone("512-555-0101"),
            Email.CONTENT_ITEM_TYPE to mapOf(Email.ADDRESS to "ada@example.com", Email.TYPE to Email.TYPE_WORK),
            Nickname.CONTENT_ITEM_TYPE to mapOf(Nickname.NAME to "Ace"),
            Note.CONTENT_ITEM_TYPE to mapOf(Note.NOTE to "Likes tea"),
            Website.CONTENT_ITEM_TYPE to mapOf(Website.URL to "https://example.com"),
            Organization.CONTENT_ITEM_TYPE to mapOf(Organization.COMPANY to "Analytical", Organization.TITLE to "Engineer"),
            Relation.CONTENT_ITEM_TYPE to mapOf(Relation.NAME to "Bob Sample", Relation.TYPE to Relation.TYPE_SPOUSE),
            Event.CONTENT_ITEM_TYPE to mapOf(Event.START_DATE to "1990-12-10", Event.TYPE to Event.TYPE_BIRTHDAY),
            StructuredPostal.CONTENT_ITEM_TYPE to mapOf(StructuredPostal.STREET to "1 Test Way", StructuredPostal.CITY to "Austin"),
            GroupMembership.CONTENT_ITEM_TYPE to mapOf(GroupMembership.GROUP_ROW_ID to friends),
            GroupMembership.CONTENT_ITEM_TYPE to mapOf(GroupMembership.GROUP_ROW_ID to system),
            starred = true,
        )

        val fields = reader.read(fake.source).single().record.fields
        val values = fields.groupBy({ it.kind }, { it.value.split(SEPARATOR).filter(String::isNotEmpty) })

        assertEquals(listOf(listOf("Ada", "Example")), values[Kind.NAME])
        assertEquals(listOf(listOf("512-555-0101")), values[Kind.PHONE])
        assertEquals(listOf(listOf("ada@example.com")), values[Kind.EMAIL])
        assertEquals(listOf(listOf("Ace")), values[Kind.NICKNAME])
        assertEquals(listOf(listOf("Likes tea")), values[Kind.NOTE])
        assertEquals(listOf(listOf("https://example.com")), values[Kind.WEBSITE])
        assertEquals(listOf(listOf("Analytical", "Engineer")), values[Kind.ORGANIZATION])
        assertEquals(listOf(listOf("Bob Sample")), values[Kind.RELATION])
        assertEquals(listOf(listOf("1990-12-10")), values[Kind.EVENT])
        assertEquals(listOf(listOf("1 Test Way", "Austin")), values[Kind.ADDRESS])
        assertEquals("the system group is not a label", listOf(listOf("Friends")), values[Kind.LABEL])
        assertTrue(Field(Kind.STAR, "yes") in fields)
    }

    @Test
    fun givesTheMatcherNamesEmailsAndPhones() {
        fake.add(
            fake.source,
            name("Ada", "Example"),
            phone("512-555-0101"),
            Email.CONTENT_ITEM_TYPE to mapOf(Email.ADDRESS to "ada@example.com"),
        )

        val contact = reader.read(fake.source).single().record.contact

        assertEquals("Ada Example", contact.name)
        assertEquals(listOf("512-555-0101"), contact.phones)
        assertEquals(listOf("ada@example.com"), contact.emails)
    }

    @Test
    fun namesABusinessByItsCompany() {
        fake.add(fake.source, Organization.CONTENT_ITEM_TYPE to mapOf(Organization.COMPANY to "Acme Plumbing"))

        assertEquals("Acme Plumbing", reader.read(fake.source).single().record.contact.name)
    }

    @Test
    fun reportsDetailsItDoesNotUnderstand() {
        fake.add(fake.source, name("Ada", "Example"), "vnd.example/mystery" to mapOf("data1" to "?"))

        assertEquals(setOf("vnd.example/mystery"), reader.read(fake.source).single().unsupported)
    }

    @Test
    @Suppress("DEPRECATION")
    fun readsChatHandlesInternetCallAddressesAndCustomFields() {
        fake.add(
            fake.source,
            name("Ada", "Example"),
            Im.CONTENT_ITEM_TYPE to mapOf(Im.DATA to "ada_chat", Im.PROTOCOL to Im.PROTOCOL_JABBER),
            SipAddress.CONTENT_ITEM_TYPE to mapOf(SipAddress.SIP_ADDRESS to "ada@sip.example.com"),
            "vnd.com.google.cursor.item/contact_user_defined_field" to mapOf("data1" to "Locker", "data2" to "42"),
        )

        val read = reader.read(fake.source).single()
        val chats = read.record.fields.filter { it.kind == Kind.CHAT }.map { it.value }

        assertEquals(listOf("ada_chat", "ada@sip.example.com"), chats)
        assertTrue(Field(Kind.CUSTOM, "42", "Locker") in read.record.fields)
        assertEquals(emptySet<String>(), read.unsupported)
    }
}
