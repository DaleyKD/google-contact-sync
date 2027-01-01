package com.delyk.contactcopy.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AboutTest {
    @Test
    fun `names the version and the day it was built`() {
        assertEquals("Version 0.1 (1) \u00b7 built 2026-12-31", versionLine("0.1", 1, "2026-12-31"))
    }
}
