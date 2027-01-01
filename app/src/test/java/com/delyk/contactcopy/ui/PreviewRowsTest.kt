package com.delyk.contactcopy.ui

import com.delyk.contactcopy.contacts.AccountRef
import com.delyk.contactcopy.contacts.Choices
import com.delyk.contactcopy.contacts.Preview
import com.delyk.contactcopy.contacts.ReadContact
import com.delyk.contactcopy.contacts.SEPARATOR
import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Contact
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import com.delyk.contactcopy.core.Plan
import com.delyk.contactcopy.core.PlanItem
import com.delyk.contactcopy.core.Record
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PreviewRowsTest {
    private fun read(id: String, name: String, vararg fields: Field) =
        ReadContact(id.hashCode().toLong(), id, Record(Contact(id, name), fields.toList()))

    private val ace = Field(Kind.NICKNAME, "Ace")
    private val addie = Field(Kind.NICKNAME, "Addie")
    private val conflict = Change.Conflict(ace, addie)

    private val preview = Preview(
        Plan(
            listOf(
                PlanItem.Add("s1"),
                PlanItem.Update("s2", "t2", listOf(Change.Add(Field(Kind.PHONE, "512-555-0101", "#2")), conflict)),
                PlanItem.Delete("s9", "t9"),
                PlanItem.Decide("s3", listOf("t3")),
            ),
        ),
        source = listOf(
            read("s1", "Ada", Field(Kind.EMAIL, "ada@example.com", "#2"), Field(Kind.RELATION, "Bob", "#14")),
            read("s2", "Bea"),
            read("s3", ""),
        ),
        target = listOf(read("t2", "Bea"), read("t3", "Cy", Field(Kind.PHONE, "737-555-0199", "Cabin")), read("t9", "Old")),
    )

    private fun row(section: Section, choices: Choices = Choices()) =
        rows(preview, choices).single { it.section == section }

    @Test
    fun `rows that need the user come first`() {
        assertEquals(
            listOf(Section.DECIDE, Section.DELETE, Section.UPDATE, Section.ADD),
            rows(preview, Choices()).map { it.section },
        )
    }

    @Test
    fun `details show the value with a capitalized label, as Google Contacts does`() {
        assertEquals(
            listOf(Detail("ada@example.com", "Email \u00B7 Work"), Detail("Bob", "Relationship \u00B7 Spouse")),
            row(Section.ADD).details,
        )
        assertEquals(listOf(Detail("512-555-0101", "Add \u00B7 Phone \u00B7 Mobile")), row(Section.UPDATE).details)
        assertEquals(listOf(conflict), row(Section.UPDATE).conflicts)
    }

    @Test
    fun `dates, stars and replaced values read naturally`() {
        assertEquals(Detail("1990-05-01", "Birthday"), describe(Field(Kind.EVENT, "1990-05-01", "#3")))
        assertEquals(Detail("Starred", ""), describe(Field(Kind.STAR, "1")))
        assertEquals(Detail("Ace", "Change \u00B7 Nickname \u00B7 was Addie"), describe(Change.Replace(addie, ace)))
        assertEquals("Nickname: the original has Ace, Gmail has Addie", question(conflict))
    }

    @Test
    fun `a doubtful match shows who it might be`() {
        val decide = row(Section.DECIDE)

        assertEquals("(no name)", decide.name)
        assertEquals(
            listOf(Candidate("t3", "Cy", listOf(Detail("737-555-0199", "Phone \u00B7 Cabin")))),
            decide.candidates,
        )
    }

    @Test
    fun `a deletion says what happened and what ticking does`() {
        assertEquals(
            "No longer in work@x. Tick to delete the copy in home@x, or leave it unticked to keep it.",
            explain(Section.DELETE, "work@x", "home@x"),
        )
        assertEquals(
            "You deleted this copy from home@x. Tick to copy it from work@x again.",
            explain(Section.RECREATE, "work@x", "home@x"),
        )
    }

    @Test
    fun `additions start ticked and deletions do not`() {
        assertEquals(true, row(Section.ADD).ticked)
        assertEquals("Old", row(Section.DELETE).name)
        assertEquals(false, row(Section.DELETE).ticked)
    }

    @Test
    fun `ticking changes the right choice`() {
        val unticked = Choices().toggle(row(Section.ADD))
        val approved = Choices().toggle(row(Section.DELETE))

        assertEquals(Choices(skip = setOf("s1")), unticked)
        assertEquals(Choices(delete = setOf("s9")), approved)
        assertEquals(Choices(), unticked.toggle(row(Section.ADD, unticked)))
    }

    @Test
    fun `select none and select all never approve deletions`() {
        val all = rows(preview, Choices())
        val none = Choices(delete = setOf("s9")).tickAll(all, false)

        assertEquals(Choices(skip = setOf("s1", "s2"), delete = setOf("s9")), none)
        assertEquals(Choices(delete = setOf("s9")), none.tickAll(all, true))
    }

    @Test
    fun `a conflict has one answer at a time`() {
        val mine = Choices().settle("s2", conflict, keepMine = true)
        val theirs = mine.settle("s2", conflict, keepMine = false)

        assertEquals(setOf(conflict), mine.keepMine["s2"])
        assertEquals(setOf(conflict), theirs.useSource["s2"])
        assertEquals(emptySet<Change.Conflict>(), theirs.keepMine["s2"])
    }

    @Test
    fun `the count covers only what will be acted on`() {
        fun count(choices: Choices) = pendingCount(rows(preview, choices), choices)

        assertEquals(2, count(Choices()))
        assertEquals(4, count(Choices(delete = setOf("s9")).decide("s3", null)))
        assertEquals(2, count(Choices().decide("s3", "t3").undecide("s3")))
    }

    @Test
    fun `a match says which Gmail contact it goes with`() {
        val matching = preview.copy(plan = Plan(listOf(PlanItem.Match("s1", "t3", emptyList()))))

        val row = rows(matching, Choices()).single()
        assertEquals(Existing("Cy", listOf(Detail("737-555-0199", "Phone \u00B7 Cabin"))), row.existing)
        assertEquals(emptyList<Detail>(), row.details)
    }

    @Test
    fun `a collapsed row shows a short summary`() {
        fun row(vararg values: String) =
            Row(Section.ADD, "s1", "Ada", values.map { Detail(it, "Phone") }, ticked = true)

        assertEquals("", summary(row()))
        assertEquals("1", summary(row("1")))
        assertEquals("1  +2 more", summary(row("1", "2", "3")))
        assertEquals("Needs your choice", summary(row().copy(conflicts = listOf(conflict))))
        val same = row().copy(section = Section.MATCH, existing = Existing("Ada", emptyList()))
        assertEquals("Already in Gmail", summary(same))
        assertEquals("Matches Addie", summary(same.copy(existing = Existing("Addie", emptyList()))))
        assertEquals("Already in Gmail \u00B7 1 change", summary(same.copy(details = listOf(Detail("2", "Add")))))
    }

    @Test
    fun `the apply button says what it will do`() {
        assertEquals("Nothing selected", applyLabel(0))
        assertEquals("Apply 1 change", applyLabel(1))
        assertEquals("Apply 3 changes", applyLabel(3))
    }

    @Test
    fun `the home screen counts each heading that has rows`() {
        assertEquals(
            listOf(Section.DECIDE to 1, Section.DELETE to 1, Section.UPDATE to 1, Section.ADD to 1),
            counts(rows(preview, Choices())),
        )
        assertEquals(emptyList<Pair<Section, Int>>(), counts(emptyList()))
    }

    @Test
    fun `doubtful matches and conflicts go to the decisions tab`() {
        val all = rows(preview, Choices())

        assertEquals(listOf("s3", "s2"), decisionRows(all).map { it.id })
        assertEquals(listOf("s9", "s1"), changeRows(all).map { it.id })
    }

    @Test
    fun `the decisions badge counts what is still unanswered`() {
        fun left(choices: Choices) = unanswered(rows(preview, choices), choices)

        assertEquals(2, left(Choices()))
        assertEquals(1, left(Choices().decide("s3", null)))
        assertEquals(0, left(Choices().decide("s3", null).settle("s2", conflict, keepMine = true)))
    }

    @Test
    fun `search looks at names and details, and a heading can be picked`() {
        val all = rows(preview, Choices())

        assertEquals(listOf("s1"), filter(all, " ADA ").map { it.id })
        assertEquals(listOf("s2"), filter(all, "555-0101").map { it.id })
        assertEquals(listOf("s9"), filter(all, "", Section.DELETE).map { it.id })
        assertEquals(all, filter(all, ""))
    }

    @Test
    fun `home tiles agree with what the tabs list`() {
        val all = rows(preview, Choices())

        assertEquals(
            listOf(Section.DECIDE to 2, Section.DELETE to 1, Section.ADD to 1),
            tiles(all),
        )
    }

    @Test
    fun `the menu says how many it will tick when the list is narrowed`() {
        val all = rows(preview, Choices())

        assertEquals("Select all" to "Deselect all", tickLabels(all, all))
        // Deletions are never ticked from the menu, so they aren't counted.
        assertEquals("Select these 1" to "Deselect these 1", tickLabels(filter(all, "ada"), all))
    }

    @Test
    fun `a photo is named, not shown as its fingerprint`() {
        val old = Field(Kind.PHOTO, "1f2e")
        val new = Field(Kind.PHOTO, "9a8b")

        assertEquals(Detail("Included", "Photo"), describe(new))
        assertEquals(Detail("New photo", "Change \u00B7 Photo"), describe(Change.Replace(old, new)))
        assertEquals("Photo: the original and Gmail have different photos", question(Change.Conflict(new, old)))
        assertEquals("Photo: the original has one, Gmail has none", question(Change.Conflict(new, null)))
    }

    @Test
    fun `a row knows where to find each side's picture`() {
        val pictured = preview.copy(
            plan = Plan(listOf(PlanItem.Add("s1"), PlanItem.Match("s2", "t2", emptyList()), PlanItem.Delete("s9", "t9"))),
            source = listOf(read("s1", "Ada", Field(Kind.PHOTO, "a")), read("s2", "Bea")),
            target = listOf(read("t2", "Bea", Field(Kind.PHOTO, "b")), read("t9", "Old")),
        )
        val all = rows(pictured, Choices()).associateBy { it.id }

        assertEquals("s1".hashCode().toLong() to null, all.getValue("s1").let { it.originalPhoto to it.copyPhoto })
        assertEquals(null to "t2".hashCode().toLong(), all.getValue("s2").let { it.originalPhoto to it.copyPhoto })
        assertEquals(null to null, all.getValue("s9").let { it.originalPhoto to it.copyPhoto })
    }

    @Test
    fun `file as reads as Google names it`() {
        assertEquals(Detail("Example, Ada", "File as"), describe(Field(Kind.FILE_AS, "Example, Ada")))
    }

    @Test
    fun `Google's extra details show their text, never their codes`() {
        fun extra(vararg columns: String) = describe(Field(Kind.GOOGLE_EXTRA, columns.joinToString("\u001F")))

        assertEquals(Detail("Florist", "Google extra"), extra("", "", "1", "", "", "", "Florist"))
        assertEquals(Detail("Included", "Google extra"), extra("", "", "2"))
    }

    @Test
    fun `the account sheet lists Google accounts and leaves out the phone's other stores`() {
        val work = AccountRef("work@x", "com.google")
        val home = AccountRef("home@x", "com.google")
        val phone = AccountRef("Phone", "vnd.sec.contact.phone")

        assertEquals(listOf(home, work), offered(listOf(home, phone, work)))
        assertEquals(listOf(phone), offered(listOf(phone)))
    }

    @Test
    fun `every Google account on the phone is listed, with or without contacts`() {
        val work = AccountRef("work@x", "com.google")
        val phone = AccountRef("Phone", "vnd.sec.contact.phone")

        val all = everyAccount(listOf(work, phone), listOf("work@x", "empty@x"))

        assertEquals(listOf(AccountRef("empty@x", "com.google"), phone, work), all)
    }

    /** A contact with the name parts the phone keeps: prefix, given, middle, family, suffix and phonetics. */
    private fun named(id: String, display: String, given: String, family: String, prefix: String = "") =
        read(id, display, Field(Kind.NAME, listOf(prefix, given, "", family, "", "", "", "").joinToString("$SEPARATOR")))

    private val people = Preview(
        Plan(listOf("1", "2", "3", "4").map { PlanItem.Add(it) }),
        source = listOf(
            named("1", "Dr. Amy Young", "Amy", "Young", prefix = "Dr."),
            named("2", "Zed Brown", "Zed", "Brown"),
            // A business has no name parts.
            read("3", "Corner Bakery"),
            named("4", "bob brown", "bob", "brown"),
        ),
        target = emptyList(),
    )

    private fun names(order: SortBy) = rows(people, Choices(), order).map { it.name }

    @Test
    fun `contacts sort by first name, ignoring titles`() {
        assertEquals(listOf("Dr. Amy Young", "bob brown", "Corner Bakery", "Zed Brown"), names(SortBy.FIRST_NAME))
    }

    @Test
    fun `contacts sort by last name, and those without one by the name they have`() {
        assertEquals(listOf("bob brown", "Zed Brown", "Corner Bakery", "Dr. Amy Young"), names(SortBy.LAST_NAME))
    }


    private val photo = Change.Conflict(Field(Kind.PHOTO, "a"), Field(Kind.PHOTO, "b"))
    private val note = Change.Conflict(Field(Kind.NOTE, "x"), Field(Kind.NOTE, "y"))

    private val differing = listOf(
        Row(Section.UPDATE, "1", "Ada", conflicts = listOf(photo, note)),
        Row(Section.MATCH, "2", "Bea", conflicts = listOf(photo)),
        Row(Section.DECIDE, "3", "Cy"),
    )

    @Test
    fun `unanswered differences are counted by kind`() {
        assertEquals(listOf(Kind.NOTE to 1, Kind.PHOTO to 2), differences(differing, Choices()))
        assertEquals(
            listOf(Kind.NOTE to 1, Kind.PHOTO to 1),
            differences(differing, Choices().settle("2", photo, keepMine = true)),
        )
    }

    @Test
    fun `one action answers every difference of one kind and no other`() {
        val choices = Choices().settleAll(differing, Kind.PHOTO, keepMine = true)

        assertEquals(setOf(photo), choices.keepMine["1"])
        assertEquals(setOf(photo), choices.keepMine["2"])
        assertEquals(listOf(Kind.NOTE to 1), differences(differing, choices))
        assertEquals(emptyMap<String, String?>(), choices.decisions)
    }

    @Test
    fun `answering many leaves the answers already given`() {
        val choices = Choices().settle("2", photo, keepMine = false).settleAll(differing, Kind.PHOTO, keepMine = true)

        assertEquals(setOf(photo), choices.useSource["2"])
        assertEquals(emptySet<Change.Conflict>(), choices.keepMine["2"].orEmpty())
    }

    @Test
    fun `clearing answers leaves doubtful matches decided`() {
        val choices = Choices().decide("3", null).settleAll(differing, Kind.PHOTO, keepMine = false).clearAnswers()

        assertEquals(emptyMap<String, Set<Change.Conflict>>(), choices.useSource)
        assertEquals(emptyMap<String, Set<Change.Conflict>>(), choices.keepMine)
        assertEquals(mapOf<String, String?>("3" to null), choices.decisions)
    }

}
