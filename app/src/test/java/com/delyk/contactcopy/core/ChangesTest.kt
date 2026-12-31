package com.delyk.contactcopy.core

import com.delyk.contactcopy.core.Change.Add
import com.delyk.contactcopy.core.Change.Conflict
import com.delyk.contactcopy.core.Change.Remove
import com.delyk.contactcopy.core.Change.Replace
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ChangesTest {
    private val home = Field(Kind.PHONE, "512-555-0101", "home")
    private val work = Field(Kind.PHONE, "512-555-0102", "work")
    private val mine = Field(Kind.PHONE, "737-555-0199", "mobile")
    private val nick = Field(Kind.NICKNAME, "Ace")

    private fun changes(base: List<Field>, source: List<Field>, target: List<Field>) =
        detectChanges(base, source, target)

    @Test
    fun `identical contacts need no changes`() {
        assertEquals(emptyList<Change>(), changes(listOf(home), listOf(home), listOf(home)))
    }

    @Test
    fun `a new source detail is added`() {
        assertEquals(listOf(Add(work)), changes(listOf(home), listOf(home, work), listOf(home)))
    }

    @Test
    fun `a detail removed at the source is removed from the copy`() {
        assertEquals(listOf(Remove(work)), changes(listOf(home, work), listOf(home), listOf(home, work)))
    }

    @Test
    fun `a changed number replaces the copied one`() {
        assertEquals(
            listOf(Remove(home), Add(work)),
            changes(listOf(home), listOf(work), listOf(home)),
        )
    }

    @Test
    fun `details added in Gmail stay`() {
        assertEquals(emptyList<Change>(), changes(listOf(home), listOf(home), listOf(home, mine)))
        assertEquals(emptyList<Change>(), changes(emptyList(), emptyList(), listOf(mine, nick)))
    }

    @Test
    fun `formatting is not a change`() {
        val reformatted = home.copy(value = "+1 (512) 555-0101")
        val email = Field(Kind.EMAIL, "ada@example.com")

        assertEquals(
            emptyList<Change>(),
            changes(listOf(home, email), listOf(home, email), listOf(reformatted, email.copy(value = "Ada@Example.com"))),
        )
    }

    @Test
    fun `a new label at the source is applied`() {
        val moved = home.copy(label = "work")

        assertEquals(listOf(Replace(home, moved)), changes(listOf(home), listOf(moved), listOf(home)))
    }

    @Test
    fun `a new value for a one-of-a-kind detail replaces the copied one`() {
        val newNick = nick.copy(value = "Countess")

        assertEquals(listOf(Replace(nick, newNick)), changes(listOf(nick), listOf(newNick), listOf(nick)))
    }

    @Test
    fun `a copied value edited in Gmail is the user's choice`() {
        val edited = nick.copy(value = "Addie")

        assertEquals(listOf(Conflict(nick, edited)), changes(listOf(nick), listOf(nick.copy()), listOf(edited)))
    }

    @Test
    fun `a copied value deleted in Gmail is the user's choice`() {
        assertEquals(listOf(Conflict(home, null)), changes(listOf(home), listOf(home), emptyList()))
    }

    @Test
    fun `different one-of-a-kind values on a first match are the user's choice`() {
        val theirs = nick.copy(value = "Addie")

        assertEquals(listOf(Conflict(nick, theirs)), changes(emptyList(), listOf(nick), listOf(theirs)))
    }

    @Test
    fun `a choice already made is not asked again`() {
        // The source value is remembered, and Gmail still differs: nothing has changed since.
        val edited = nick.copy(value = "Addie")

        assertEquals(
            listOf(Conflict(nick, edited)),
            changes(listOf(nick), listOf(nick), listOf(edited)),
        )
        assertEquals(
            emptyList<Change>(),
            detectChanges(listOf(nick), listOf(nick), listOf(edited), declined = listOf(nick)),
        )
    }
}
