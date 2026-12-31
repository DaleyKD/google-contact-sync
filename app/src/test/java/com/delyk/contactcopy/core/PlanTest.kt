package com.delyk.contactcopy.core

import com.delyk.contactcopy.core.PlanItem.Add
import com.delyk.contactcopy.core.PlanItem.Decide
import com.delyk.contactcopy.core.PlanItem.Delete
import com.delyk.contactcopy.core.PlanItem.Match
import com.delyk.contactcopy.core.PlanItem.Recreate
import com.delyk.contactcopy.core.PlanItem.Update
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlanTest {
    private fun person(id: String, name: String, vararg phones: String) = Record(
        Contact(id, name, phones = phones.toList()),
        listOf(Field(Kind.NAME, name)) + phones.map { Field(Kind.PHONE, it) },
    )

    private fun paired(source: Record, targetId: String) = Pairing(source.contact.id, targetId, source.fields)

    private val ada = person("s1", "Ada Example", "512-555-0101")
    private val adaCopy = person("t1", "Ada Example", "512-555-0101")

    @Test
    fun `a first run adds what is missing and matches what was copied by hand`() {
        val bob = person("s2", "Bob Sample", "512-555-0102")

        assertEquals(
            Plan(listOf(Match("s1", "t1", emptyList()), Add("s2"))),
            buildPlan(listOf(ada, bob), listOf(adaCopy)),
        )
    }

    @Test
    fun `running again with nothing changed gives an empty preview`() {
        assertEquals(Plan(emptyList()), buildPlan(listOf(ada), listOf(adaCopy), listOf(paired(ada, "t1"))))
    }

    @Test
    fun `a changed original updates its copy`() {
        val moved = person("s1", "Ada Example", "512-555-0177")

        assertEquals(
            Plan(
                listOf(
                    Update(
                        "s1", "t1",
                        listOf(
                            Change.Remove(Field(Kind.PHONE, "512-555-0101")),
                            Change.Add(Field(Kind.PHONE, "512-555-0177")),
                        ),
                    ),
                ),
            ),
            buildPlan(listOf(moved), listOf(adaCopy), listOf(paired(ada, "t1"))),
        )
    }

    @Test
    fun `doubtful and missing copies are passed to the user`() {
        val bob = person("s2", "Bob Sample", "512-555-0102")
        val namesake = person("t9", "Ada Example", "737-555-0199")

        assertEquals(
            Plan(listOf(Decide("s1", listOf("t9")), Recreate("s2"))),
            buildPlan(listOf(ada, bob), listOf(namesake), listOf(paired(bob, "t2"))),
        )
    }

    @Test
    fun `a deleted original is offered for deletion`() {
        val bob = person("s2", "Bob Sample")
        val bobCopy = person("t2", "Bob Sample")

        assertEquals(
            Plan(listOf(Delete("s2", "t2"))),
            buildPlan(listOf(ada), listOf(adaCopy, bobCopy), listOf(paired(ada, "t1"), paired(bob, "t2"))),
        )
    }

    @Test
    fun `a replaced original takes over its copy instead of deleting it`() {
        val merged = person("s5", "Ada Example", "512-555-0101")

        assertEquals(
            Plan(listOf(Match("s5", "t1", emptyList()))),
            buildPlan(listOf(merged), listOf(adaCopy), listOf(paired(ada, "t1"))),
        )
    }

    @Test
    fun `an empty source never leads to deletions`() {
        val plan = buildPlan(emptyList(), listOf(adaCopy), listOf(paired(ada, "t1")))

        assertEquals(Plan(emptyList(), deletionsBlocked = true), plan)
    }

    @Test
    fun `losing most originals at once blocks deletions`() {
        val originals = (1..10).map { person("s$it", "Person $it") }
        val copies = (1..10).map { person("t$it", "Person $it") }
        val pairings = (1..10).map { paired(originals[it - 1], "t$it") }

        assertTrue(buildPlan(originals.take(4), copies, pairings).deletionsBlocked)
        assertFalse(buildPlan(originals.take(5), copies, pairings).deletionsBlocked)
    }

    @Test
    fun `contacts already removed from both accounts do not block deletions`() {
        val originals = (1..10).map { person("s$it", "Person $it") }
        val pairings = (1..10).map { paired(originals[it - 1], "t$it") }
        // Eight are gone from both sides; one of the other two has only lost its original.
        val copies = listOf(person("t9", "Person 9"), person("t10", "Person 10"))

        assertEquals(
            Plan(listOf(Delete("s10", "t10"))),
            buildPlan(listOf(originals[8]), copies, pairings),
        )
    }
}
