package com.delyk.contactcopy.contacts

import android.content.ContentUris
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.RawContacts
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import com.delyk.contactcopy.core.PlanItem
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CopierTest {
    private val fake = FakeContacts()
    private val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "test-matches.json")
    private val reader by lazy { ContactsReader(fake.resolver) }
    private val copier by lazy { copier() }

    private fun copier() = Copier(fake.resolver, MatchStore(file), fake.source, fake.target)

    @Before fun setUp() {
        file.delete()
        fake.create()
    }

    @After fun tearDown() {
        fake.remove()
        file.delete()
    }

    private fun add(account: AccountRef, given: String, number: String? = null, nickname: String? = null, sourceId: String? = null): Long {
        val rows = mutableListOf<Pair<String, Map<String, Any>>>(
            StructuredName.CONTENT_ITEM_TYPE to mapOf(StructuredName.GIVEN_NAME to given),
        )
        number?.let { rows += Phone.CONTENT_ITEM_TYPE to mapOf(Phone.NUMBER to it, Phone.TYPE to Phone.TYPE_MOBILE) }
        nickname?.let { rows += Nickname.CONTENT_ITEM_TYPE to mapOf(Nickname.NAME to it) }
        return fake.add(account, *rows.toTypedArray(), sourceId = sourceId)
    }

    private fun delete(rawContactId: Long) {
        fake.resolver.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawContactId), null, null)
    }

    private fun targetNames() = reader.read(fake.target).map { it.record.contact.name }.sorted()

    private fun run(choices: Choices = Choices()) = copier.apply(copier.preview(), choices)

    private fun items() = copier.preview().plan.items

    @Test
    fun previewChangesNothing() {
        add(fake.source, "Ada", "512-555-0101")

        assertEquals(listOf(PlanItem.Add::class), items().map { it::class })
        assertEquals(emptyList<String>(), targetNames())
    }

    @Test
    fun runningTwiceCreatesNoDuplicates() {
        add(fake.source, "Ada", "512-555-0101")
        add(fake.source, "Bob")
        add(fake.target, "Bob")

        assertEquals(ApplyResult.Done, run())

        assertEquals(listOf("Ada", "Bob"), targetNames())
        assertEquals(emptyList<PlanItem>(), items())
    }

    @Test
    fun aPairSurvivesTheCopyGettingItsSourceIdAfterSync() {
        add(fake.source, "Ada", sourceId = "s-ada")
        run()
        val copy = reader.read(fake.target).single().rawContactId
        fake.resolver.update(
            ContentUris.withAppendedId(RawContacts.CONTENT_URI, copy),
            android.content.ContentValues().apply { put(RawContacts.SOURCE_ID, "t-ada") }, null, null,
        )

        assertEquals(emptyList<PlanItem>(), items())
    }

    @Test
    fun nothingIsWrittenIfContactsChangedSinceThePreview() {
        add(fake.source, "Ada")
        val preview = copier.preview()
        add(fake.source, "Bob")

        val result = copier.apply(preview)

        assertTrue(result is ApplyResult.Stale)
        assertEquals(emptyList<String>(), targetNames())
    }

    @Test
    fun deletionsHappenOnlyWhenTicked() {
        add(fake.source, "Ada", sourceId = "s-ada")
        val bob = add(fake.source, "Bob", sourceId = "s-bob")
        run()
        delete(bob)

        run()
        assertEquals(listOf("Ada", "Bob"), targetNames())

        run(Choices(delete = setOf("s-bob")))
        assertEquals(listOf("Ada"), targetNames())
        assertEquals(emptyList<PlanItem>(), items())
    }

    @Test
    fun aCopyDeletedInGmailComesBackOnlyWhenTicked() {
        add(fake.source, "Ada", sourceId = "s-ada")
        run()
        delete(reader.read(fake.target).single().rawContactId)

        run()
        assertEquals(emptyList<String>(), targetNames())

        run(Choices(recreate = setOf("s-ada")))
        assertEquals(listOf("Ada"), targetNames())
        assertEquals(emptyList<PlanItem>(), items())
    }

    @Test
    fun aDoubtfulMatchWaitsForADecision() {
        add(fake.source, "Ada", "512-555-0101", sourceId = "s-ada")
        add(fake.target, "Ada", "737-555-0199", sourceId = "t-ada")

        run()
        assertEquals(1, reader.read(fake.target).size)
        assertEquals(listOf(PlanItem.Decide("s-ada", listOf("t-ada"))), items())

        run(Choices(decisions = mapOf("s-ada" to "t-ada")))

        val phones = reader.read(fake.target).single().record.contact.phones
        assertEquals(listOf("512-555-0101", "737-555-0199"), phones.sorted())
        assertEquals(emptyList<PlanItem>(), items())
    }

    private fun conflictingNicknames(): Change.Conflict {
        add(fake.source, "Ada", nickname = "Ace", sourceId = "s-ada")
        add(fake.target, "Ada", nickname = "Addie")
        return (items().single() as PlanItem.Match).changes.single() as Change.Conflict
    }

    private fun nickname() =
        reader.read(fake.target).single().record.fields.single { it.kind == Kind.NICKNAME }

    @Test
    fun anUnsettledConflictIsAskedAgain() {
        val conflict = conflictingNicknames()

        run()

        assertEquals(Field(Kind.NICKNAME, "Addie"), nickname())
        assertEquals(listOf(conflict), (items().single() as PlanItem.Update).changes)
    }

    @Test
    fun keepingMineIsRemembered() {
        val conflict = conflictingNicknames()

        run(Choices(keepMine = mapOf("s-ada" to setOf(conflict))))

        assertEquals(Field(Kind.NICKNAME, "Addie"), nickname())
        assertEquals(emptyList<PlanItem>(), items())
    }

    @Test
    fun usingTheSourceValueReplacesMine() {
        val conflict = conflictingNicknames()

        run(Choices(useSource = mapOf("s-ada" to setOf(conflict))))

        assertEquals(Field(Kind.NICKNAME, "Ace"), nickname())
        assertEquals(emptyList<PlanItem>(), items())
    }

    @Test
    fun theOriginalsAreNeverTouched() {
        add(fake.source, "Ada", "512-555-0101", sourceId = "s-ada")
        add(fake.target, "Ada", "512-555-0101", nickname = "Addie")
        add(fake.source, "Cy", sourceId = "s-cy")
        val before = reader.read(fake.source)

        run()

        assertEquals(listOf("Ada", "Cy"), targetNames())
        assertEquals(before, reader.read(fake.source))
    }

    @Test
    fun refusesToCopyAnAccountOntoItself() {
        assertThrows(IllegalArgumentException::class.java) {
            Copier(fake.resolver, MatchStore(file), fake.source, fake.source)
        }
    }

    @Test
    fun aDamagedMatchListIsAnErrorNotAnEmptyList() {
        file.writeText("not json")

        assertThrows(Exception::class.java) { MatchStore(file).load(fake.source, fake.target) }
    }

    @Test
    fun anUntickedContactIsLeftForNextTime() {
        add(fake.source, "Ada", sourceId = "s-ada")
        add(fake.source, "Bob", sourceId = "s-bob")

        run(Choices(skip = setOf("s-bob")))

        assertEquals(listOf("Ada"), targetNames())
        assertEquals(listOf(PlanItem.Add("s-bob")), items())
    }
}
