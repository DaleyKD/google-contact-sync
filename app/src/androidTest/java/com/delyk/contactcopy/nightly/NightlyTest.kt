package com.delyk.contactcopy.nightly

import android.content.ContentUris
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.RawContacts
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.delyk.contactcopy.contacts.AccountRef
import com.delyk.contactcopy.contacts.ContactsReader
import com.delyk.contactcopy.contacts.FakeContacts
import com.delyk.contactcopy.contacts.MatchStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NightlyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fake = FakeContacts()
    private val file = File(context.cacheDir, "nightly-matches.json")

    @Before fun setUp() {
        file.delete()
        fake.create()
    }

    @After fun tearDown() {
        turnOff(context)
        fake.remove()
        file.delete()
    }

    private fun add(account: AccountRef, given: String) =
        fake.add(account, StructuredName.CONTENT_ITEM_TYPE to mapOf(StructuredName.GIVEN_NAME to given))

    private fun run(present: List<AccountRef> = listOf(fake.source, fake.target)) =
        runUnattended(fake.resolver, MatchStore(file), fake.source, fake.target, present)

    private fun targetNames() =
        ContactsReader(fake.resolver).read(fake.target).map { it.record.contact.name }.sorted()

    @Test
    fun addsNewContactsButNeverDeletes() {
        val ada = add(fake.source, "Ada")
        assertEquals(1, run().added)

        fake.resolver.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, ada), null, null)
        add(fake.source, "Bob")
        val report = run()

        assertEquals(listOf("Ada", "Bob"), targetNames())
        assertEquals(1, report.waiting.size)
    }

    @Test
    fun aMissingAccountStopsTheRunBeforeAnythingIsWritten() {
        add(fake.source, "Ada")

        assertThrows(IllegalStateException::class.java) { run(present = listOf(fake.source)) }

        assertEquals(emptyList<String>(), targetNames())
    }

    @Test
    fun turningOnSchedulesADailyJobForWhenThePhoneIsChargingAndIdle() {
        turnOn(context)

        val job = scheduled(context)!!
        assertEquals(24 * 60 * 60 * 1000L, job.intervalMillis)
        assertTrue(job.isRequireCharging)
        assertTrue(job.isRequireDeviceIdle)
        assertTrue(job.isPersisted)

        turnOff(context)
        assertNull(scheduled(context))
    }
}
