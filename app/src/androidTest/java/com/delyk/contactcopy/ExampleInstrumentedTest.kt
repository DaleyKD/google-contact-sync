package com.delyk.contactcopy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Proves tests run on a device. Delete once real tests exist. */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun runsInsideTheApp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("com.delyk.contactcopy", context.packageName)
    }
}
