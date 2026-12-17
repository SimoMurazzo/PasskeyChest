package app.passkeychest

import app.passkeychest.provider.SiteIcons
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.URL

class SiteIconsTest {
    @Test
    fun picksDeclaredIconsInOrderAndSkipsUnusable() {
        val html = """
            <html><head>
            <link rel="stylesheet" href="/style.css">
            <LINK REL="icon" href="/favicon-16.png" sizes="16x16">
            <link href='/favicon-32.png' rel='shortcut icon' sizes=32x32>
            <link rel="icon" type="image/svg+xml" href="/icon.svg">
            <link rel="icon" href="/logo.svg?v=2">
            <link rel="apple-touch-icon" href="touch.png">
            <link rel="icon" href="https://cdn.example.org/i.png?a=1&amp;b=2" sizes="192x192">
            <link rel="icon" href="http://insecure.example.com/x.png" sizes="512x512">
            </head></html>
        """
        val urls = SiteIcons.iconLinks(html, URL("https://example.com/app/")).map { it.toString() }
        assertEquals(
            listOf(
                "https://example.com/app/touch.png",          // 180 (apple-touch default)
                "https://cdn.example.org/i.png?a=1&b=2",      // 192
                "https://example.com/favicon-32.png",
                "https://example.com/favicon-16.png",
            ),
            urls,
        )
    }

    @Test
    fun noLinks() {
        assertEquals(emptyList<URL>(), SiteIcons.iconLinks("<html><title>x</title></html>", URL("https://example.com/")))
    }
}
