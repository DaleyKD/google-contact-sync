package com.delyk.contactcopy.contacts

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.delyk.contactcopy.core.Field
import com.delyk.contactcopy.core.Kind
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An upgrade must go on reading the match list that earlier versions wrote. These files are written out by
 * hand on purpose: if a change breaks one of them, fix the reading code, never the file.
 */
@RunWith(AndroidJUnit4::class)
class MatchStoreTest {
    private val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "old-matches.json")
    private val source = AccountRef("work@fake.test", "com.google")
    private val target = AccountRef("home@fake.test", "com.google")
    private val key = """["com.google","work@fake.test","com.google","home@fake.test"]"""

    @After fun tearDown() {
        file.delete()
    }

    private fun load(pair: String): StoredPair {
        file.writeText("""{${quoted(key)}:[$pair]}""")
        return MatchStore(file).load(source, target).single()
    }

    private fun quoted(text: String) = "\"" + text.replace("\"", "\\\"") + "\""

    @Test
    fun readsAPairFromBeforePhotosWereRemembered() {
        val pair = load(
            """{"sourceId":"s1","sourceRawId":11,"targetRawId":22,
                "base":[{"kind":"PHONE","value":"512-555-0101","label":"2"}],"declined":[]}""",
        )

        assertEquals(
            StoredPair("s1", 11, null, 22, listOf(Field(Kind.PHONE, "512-555-0101", "2"))),
            pair,
        )
    }

    @Test
    fun readsEveryKindOfDetailThatHasBeenSaved() {
        // Every kind released so far. Add to this list; never remove or rename.
        val kinds = listOf(
            "NAME", "NICKNAME", "NOTE", "PHOTO", "FILE_AS", "GOOGLE_EXTRA", "PHONE", "EMAIL", "ADDRESS",
            "RELATION", "ORGANIZATION", "EVENT", "WEBSITE", "CHAT", "CUSTOM", "LABEL", "STAR",
        )
        val base = kinds.joinToString(",") { """{"kind":"$it","value":"v","label":""}""" }

        val pair = load(
            """{"sourceId":"s1","sourceRawId":11,"targetId":"t1","targetRawId":22,
                "base":[$base],"declined":[],"photoFrom":"a","photoAs":"b"}""",
        )

        assertEquals(kinds, pair.base.map { it.kind.name })
        assertEquals("a" to "b", pair.photoFrom to pair.photoAs)
    }
}
