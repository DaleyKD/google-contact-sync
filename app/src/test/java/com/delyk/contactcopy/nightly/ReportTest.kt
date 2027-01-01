package com.delyk.contactcopy.nightly

import com.delyk.contactcopy.core.Change
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import com.delyk.contactcopy.core.Plan
import com.delyk.contactcopy.core.PlanItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReportTest {
    private val phone = Field(Kind.PHONE, "1", "")
    private val added = Change.Add(phone)
    private val conflict = Change.Conflict(phone, Field(Kind.PHONE, "2", ""))

    @Test
    fun `counts what was written and names what is left`() {
        val done = Plan(
            listOf(
                PlanItem.Add("a"),
                PlanItem.Update("b", "B", listOf(added)),
                PlanItem.Match("c", "C", emptyList()),
                PlanItem.Update("d", "D", listOf(conflict)),
            ),
        )
        val left = Plan(
            listOf(
                PlanItem.Update("d", "D", listOf(conflict)),
                PlanItem.Decide("e", listOf("E")),
                PlanItem.Delete("f", "F"),
                PlanItem.Recreate("g"),
            ),
        )

        assertEquals(Report(1, 1, setOf("conflict:d", "decide:e", "delete:f")), report(done, left))
    }

    @Test
    fun `says what happened in plain words`() {
        assertEquals("Nothing to copy.", summary(Report(0, 0, emptySet())))
        assertEquals("Added 2, updated 1.", summary(Report(2, 1, emptySet())))
        assertEquals("Added 1, updated 0. 1 waiting for you.", summary(Report(1, 0, setOf("a"))))
        assertEquals("3 waiting for you.", summary(Report(0, 0, setOf("a", "b", "c"))))
    }

    @Test
    fun `only something new is worth another notification`() {
        assertTrue(worthTelling(setOf("a"), emptySet()))
        assertTrue(worthTelling(setOf("a", "b"), setOf("a")))
        assertFalse(worthTelling(setOf("a"), setOf("a", "b")))
        assertFalse(worthTelling(emptySet(), emptySet()))
    }
}
