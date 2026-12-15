package cfd.invokeil.mail.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search syntax (screen 11 hint / screen 12 chips). */
class SearchQueryParserTest {

    @Test fun `key-value filters parse`() {
        val f = SearchQueryParser.parse("from:nina is:unread has:attachment certificate")
        assertEquals("nina", f.from)
        assertTrue(f.unreadOnly)
        assertTrue(f.hasAttachment)
        assertEquals("certificate", f.text)
    }

    @Test fun `quoted value keeps spaces`() {
        val f = SearchQueryParser.parse("from:\"Nina Patel\" hello")
        assertEquals("Nina Patel", f.from)
        assertEquals("hello", f.text)
    }

    @Test fun `dates validate iso format`() {
        val f = SearchQueryParser.parse("after:2026-12-01 before:not-a-date x")
        assertEquals("2026-12-01", f.after)
        assertNull(f.before)
    }

    @Test fun `exclusions become negative text`() {
        val f = SearchQueryParser.parse("invoice -spam")
        assertEquals("invoice -spam", f.text)
    }

    @Test fun `blank detection`() {
        assertTrue(SearchQueryParser.parse("").isBlank)
        assertFalse(SearchQueryParser.parse("is:unread").isBlank)
    }

    @Test fun `chips render for active filters`() {
        val f = SearchQueryParser.parse("from:alice is:flagged has:attachment")
        val keys = f.chips().map { it.key }
        assertEquals(listOf("from", "is", "has"), keys)
    }

    @Test fun `fts query quotes and ANDs terms`() {
        val f = SearchQueryParser.parse("tls certificate")
        assertEquals("\"tls\" AND \"certificate\"", SearchQueryParser.toFtsQuery(f))
        assertNull(SearchQueryParser.toFtsQuery(SearchFilter()))
    }

    @Test fun `fts strips dangerous characters`() {
        val f = SearchQueryParser.parse("a*b(c)")
        assertEquals("\"abc\"", SearchQueryParser.toFtsQuery(f))
    }
}
