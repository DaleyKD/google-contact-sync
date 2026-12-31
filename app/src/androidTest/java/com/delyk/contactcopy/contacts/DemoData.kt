package com.delyk.contactcopy.contacts

import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Not a test: leaves invented contacts on the emulator to try the app with. Run with "-e demo true". */
@RunWith(AndroidJUnit4::class)
class DemoData {
    @Test
    fun seed() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("demo") == "true")
        val fake = FakeContacts()
        fake.create()

        fun add(account: AccountRef, given: String, number: String? = null, email: String? = null, nickname: String? = null) {
            val rows = mutableListOf<Pair<String, Map<String, Any>>>(
                StructuredName.CONTENT_ITEM_TYPE to mapOf(StructuredName.GIVEN_NAME to given),
            )
            number?.let { rows += Phone.CONTENT_ITEM_TYPE to mapOf(Phone.NUMBER to it, Phone.TYPE to Phone.TYPE_MOBILE) }
            email?.let { rows += Email.CONTENT_ITEM_TYPE to mapOf(Email.ADDRESS to it, Email.TYPE to Email.TYPE_WORK) }
            nickname?.let { rows += Nickname.CONTENT_ITEM_TYPE to mapOf(Nickname.NAME to it) }
            fake.add(account, *rows.toTypedArray())
        }

        add(fake.source, "Ada", "512-555-0101", "ada@example.com", nickname = "Ace")
        add(fake.source, "Bob", "512-555-0102")
        add(fake.source, "Cleo", email = "cleo@example.com")
        add(fake.source, "Dana", "512-555-0104")
        add(fake.target, "Ada", "512-555-0101", "ada@example.com", nickname = "Addie")
        add(fake.target, "Bob", "512-555-0102")
        add(fake.target, "Dana", "737-555-0199")

        val given = listOf("Avery", "Blair", "Casey", "Devon", "Emery", "Finley", "Gray", "Harper", "Indy", "Jules", "Kit", "Lane", "Marlow", "Noor", "Oakley")
        val family = listOf("Alder", "Birch", "Cedar", "Dune", "Elm", "Fjord", "Grove", "Heath", "Isle", "Juniper", "Knoll", "Lake", "Moss", "North", "Orchard", "Pine", "Quarry", "Reed", "Stone", "Vale")
        var serial = 1000
        for (first in given) for (last in family) {
            serial++
            add(fake.source, "$first $last", "512-556-$serial", "${first.lowercase()}.${last.lowercase()}@example.com")
        }

        // Pictures: a few new contacts, and one pair whose two pictures differ.
        fun photo(color: Int) = Photo.CONTENT_ITEM_TYPE to mapOf<String, Any>(Photo.PHOTO to fake.picture(color))
        fun pictured(account: AccountRef, name: String, color: Int) = fake.add(
            account, StructuredName.CONTENT_ITEM_TYPE to mapOf<String, Any>(StructuredName.GIVEN_NAME to name),
            Phone.CONTENT_ITEM_TYPE to mapOf<String, Any>(Phone.NUMBER to "512-555-0150", Phone.TYPE to Phone.TYPE_MOBILE),
            photo(color),
        )
        pictured(fake.source, "Abe Picture", android.graphics.Color.rgb(230, 140, 0))
        pictured(fake.source, "Eve Portrait", android.graphics.Color.rgb(40, 90, 200))
        pictured(fake.target, "Eve Portrait", android.graphics.Color.rgb(40, 160, 90))

        // A copy whose original has since been deleted, so that there is a deletion to approve.
        add(fake.target, "Old Vendor", "737-555-0111")
        val reader = ContactsReader(fake.resolver)
        val old = reader.read(fake.target).single { it.record.contact.name == "Old Vendor" }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        MatchStore(java.io.File(context.filesDir, "matches.json")).save(
            fake.source, fake.target,
            listOf(StoredPair("gone", -1, null, old.rawContactId, old.record.fields)),
        )
    }
}
