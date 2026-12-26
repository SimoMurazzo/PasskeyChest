package app.passkeychest

import app.passkeychest.provider.RelatedOrigins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelatedOriginsTest {
    @Test fun promptNamesTheRequestingSiteWhenItIsNotTheSiteItself() {
        fun browser(origin: String) = app.passkeychest.provider.Caller(origin, "com.android.chrome", isBrowser = true)
        fun requester(site: String, related: Boolean) = app.passkeychest.provider.Caller.Requester(site, related)
        assertEquals(requester("example.org", related = true), browser("https://example.org").requester("example.com"))
        assertEquals(requester("login.example.com", related = false), browser("https://login.example.com").requester("example.com"))
        assertEquals(requester("example.com:8443", related = false), browser("https://example.com:8443").requester("example.com"))
        assertEquals(requester("login.example.com:8443", related = false),
            browser("https://login.example.com:8443").requester("example.com"))
        assertNull(browser("https://example.com").requester("example.com"))
        assertNull(browser("https://example.com:443").requester("Example.com"))
        assertNull(browser("http://localhost").requester("localhost"))
        val app = app.passkeychest.provider.Caller("android:apk-key-hash:abc", "com.example.app", isBrowser = false)
        assertNull(app.requester("example.com"))
    }

    @Test fun parsesTheOriginsArray() {
        assertEquals(listOf("https://example.org", "https://example.de"),
            RelatedOrigins.parse("""{"origins":["https://example.org", 7, "https://example.de"]}"""))
        for (bad in listOf("[]", "{}", """{"origins":"https://example.org"}""", "not json")) {
            assertTrue(runCatching { RelatedOrigins.parse(bad) }.isFailure)
        }
    }

    @Test fun matchesOnlyTheExactOrigin() {
        val list = listOf("https://example.org", "https://shop.example.de/some/path")
        assertTrue(RelatedOrigins.matches(list, "https://example.org"))
        assertTrue(RelatedOrigins.matches(list, "https://shop.example.de")) // path ignored, origin compared
        assertTrue(RelatedOrigins.matches(list, "https://example.org:443"))
        assertFalse(RelatedOrigins.matches(list, "https://www.example.org")) // subdomain is a different origin
        assertFalse(RelatedOrigins.matches(list, "http://example.org"))
        assertFalse(RelatedOrigins.matches(list, "https://example.org:8443"))
        assertFalse(RelatedOrigins.matches(list, "https://evil.example"))
        assertFalse(RelatedOrigins.matches(emptyList(), "https://example.org"))
    }

    @Test fun countsSitesByTheirNameWithoutPublicSuffix() {
        assertEquals("example", RelatedOrigins.siteLabel("www.example.co.uk"))
        assertEquals("example", RelatedOrigins.siteLabel("example.com"))
        assertNull(RelatedOrigins.siteLabel("co.uk"))
        assertNull(RelatedOrigins.siteLabel("192.168.1.5"))
    }

    @Test fun onlyTheFirstFiveSitesCount() {
        val five = listOf("https://a.com", "https://b.com", "https://c.com", "https://d.com", "https://e.com")
        // A sixth site is past the limit.
        assertFalse(RelatedOrigins.matches(five + "https://f.com", "https://f.com"))
        // But more origins of a site already seen still count, even late in the list.
        assertTrue(RelatedOrigins.matches(five + "https://a.org" + "https://f.com", "https://a.org"))
        // Same name under another suffix counts as the same site ("example" in .com and .de).
        val manyExample = listOf("https://example.com", "https://example.de", "https://example.fr", "https://example.it",
            "https://example.es", "https://example.nl", "https://other.com")
        assertTrue(RelatedOrigins.matches(manyExample, "https://example.nl"))
        assertTrue(RelatedOrigins.matches(manyExample, "https://other.com"))
        // Entries that don't parse are skipped and don't use up the limit.
        assertTrue(RelatedOrigins.matches(listOf("::bad::", "https://co.uk", "https://example.org"), "https://example.org"))
    }
}
