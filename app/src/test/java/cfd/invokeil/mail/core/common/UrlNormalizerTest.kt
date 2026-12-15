package cfd.invokeil.mail.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screen 03 URL normalization: user types a host, Dakly normalizes + guards. */
class UrlNormalizerTest {

    @Test fun `adds https scheme when missing`() {
        val r = UrlNormalizer.normalize("mail.invokeil.bond")
        assertEquals("https://mail.invokeil.bond", r.url)
        assertNull(r.error)
    }

    @Test fun `keeps explicit https and strips trailing slash`() {
        val r = UrlNormalizer.normalize("https://mail.invokeil.bond/")
        assertEquals("https://mail.invokeil.bond", r.url)
        assertNull(r.error)
    }

    @Test fun `strips paths, queries and fragments`() {
        val r = UrlNormalizer.normalize("https://mail.invokeil.bond/webmail?x=1#top")
        assertEquals("https://mail.invokeil.bond", r.url)
    }

    @Test fun `blank input errors`() {
        val r = UrlNormalizer.normalize("   ")
        assertEquals("", r.url)
        assertTrue(r.error!!.isNotBlank())
    }

    @Test fun `cleartext http rejected for public hosts`() {
        val r = UrlNormalizer.normalize("http://mail.invokeil.bond")
        assertTrue(r.error!!.contains("https"))
    }

    @Test fun `cleartext http allowed for loopback dev`() {
        val r = UrlNormalizer.normalize("http://localhost:8080")
        assertEquals("http://localhost:8080", r.url)
        assertNull(r.error)
    }

    @Test fun `isLoopback detects loopback hosts`() {
        assertTrue(UrlNormalizer.isLoopback("http://127.0.0.1:8080"))
        assertTrue(UrlNormalizer.isLoopback("http://localhost"))
        assertEquals(false, UrlNormalizer.isLoopback("https://mail.invokeil.bond"))
    }
}
