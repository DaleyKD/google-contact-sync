package com.delyk.contactcopy.core

import com.delyk.contactcopy.core.MatchResult.CopyMissing
import com.delyk.contactcopy.core.MatchResult.Linked
import com.delyk.contactcopy.core.MatchResult.Matched
import com.delyk.contactcopy.core.MatchResult.NeedsDecision
import com.delyk.contactcopy.core.MatchResult.New
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MatchingTest {
    private val ada = Contact("s1", "Ada Example", listOf("ada@example.com"), listOf("512-555-0101"))

    @Test
    fun `a contact missing from the target is new`() {
        assertEquals(listOf(New("s1")), matchContacts(listOf(ada), emptyList()))
    }

    @Test
    fun `a contact copied by hand is matched, not copied again`() {
        val copy = ada.copy(id = "t1")

        assertEquals(listOf(Matched("s1", "t1")), matchContacts(listOf(ada), listOf(copy)))
    }

    @Test
    fun `an unrelated target contact is ignored`() {
        val other = Contact("t1", "Grace Sample", listOf("grace@example.com"))

        assertEquals(listOf(New("s1")), matchContacts(listOf(ada), listOf(other)))
    }

    @Test
    fun `a remembered pair stays linked even after every detail changed`() {
        val renamed = Contact("t1", "Someone Else")

        assertEquals(
            listOf(Linked("s1", "t1")),
            matchContacts(listOf(ada), listOf(renamed), listOf(Link("s1", "t1"))),
        )
    }

    @Test
    fun `a deleted copy is reported instead of recreated`() {
        assertEquals(
            listOf(CopyMissing("s1")),
            matchContacts(listOf(ada), emptyList(), listOf(Link("s1", "t1"))),
        )
    }

    @Test
    fun `a copy whose original was merged or replaced can be matched again`() {
        val merged = ada.copy(id = "s2")
        val oldCopy = ada.copy(id = "t1")

        assertEquals(
            listOf(Matched("s2", "t1")),
            matchContacts(listOf(merged), listOf(oldCopy), listOf(Link("s1", "t1"))),
        )
    }

    @Test
    fun `formatting differences do not prevent a match`() {
        val typed = Contact("t1", "  ada   EXAMPLE ", listOf("Ada@Example.com "), listOf("+1 (512) 555-0101"))

        assertEquals(listOf(Matched("s1", "t1")), matchContacts(listOf(ada), listOf(typed)))
    }

    @Test
    fun `the same name and one shared detail is enough`() {
        val partial = Contact("t1", "Ada Example", phones = listOf("512.555.0101"))

        assertEquals(listOf(Matched("s1", "t1")), matchContacts(listOf(ada), listOf(partial)))
    }

    @Test
    fun `the same name with different details waits for a decision`() {
        val namesake = Contact("t1", "Ada Example", listOf("other@example.com"), listOf("737-555-0199"))

        assertEquals(listOf(NeedsDecision("s1", listOf("t1"))), matchContacts(listOf(ada), listOf(namesake)))
    }

    @Test
    fun `a shared phone under a different name waits for a decision`() {
        val household = Contact("t1", "The Examples", phones = listOf("512-555-0101"))

        assertEquals(listOf(NeedsDecision("s1", listOf("t1"))), matchContacts(listOf(ada), listOf(household)))
    }

    @Test
    fun `two equally good copies are not guessed between`() {
        val copies = listOf(ada.copy(id = "t1"), ada.copy(id = "t2"))

        assertEquals(listOf(NeedsDecision("s1", listOf("t1", "t2"))), matchContacts(listOf(ada), copies))
    }

    @Test
    fun `two originals cannot both take one copy`() {
        val twins = listOf(ada, ada.copy(id = "s2"))

        assertEquals(
            listOf(NeedsDecision("s1", listOf("t1")), NeedsDecision("s2", listOf("t1"))),
            matchContacts(twins, listOf(ada.copy(id = "t1"))),
        )
    }

    @Test
    fun `a clearly matched copy is not offered to a relative who shares its phone`() {
        val bob = Contact("s2", "Bob Example", phones = listOf("512-555-0101"))

        assertEquals(
            listOf(Matched("s1", "t1"), New("s2")),
            matchContacts(listOf(ada, bob), listOf(ada.copy(id = "t1"))),
        )
    }

    @Test
    fun `a name alone is a clear match when neither side has anything else`() {
        assertEquals(
            listOf(Matched("s1", "t1")),
            matchContacts(listOf(Contact("s1", "Plumber")), listOf(Contact("t1", "Plumber"))),
        )
    }

    @Test
    fun `blank names and details are not evidence`() {
        val blank = Contact("s1", "", listOf(""), listOf(" - "))

        assertEquals(listOf(New("s1")), matchContacts(listOf(blank), listOf(blank.copy(id = "t1"))))
    }
}
