package app.passkeychest

import app.passkeychest.provider.Caller
import app.passkeychest.webauthn.WebAuthn
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ClientDataHashTest {
    private val browser = Caller("https://example.com", "org.browser", isBrowser = true)
    private val app = Caller("android:apk-key-hash:abc", "com.example.app", isBrowser = false)
    private val clientData = "{\"type\":\"webauthn.get\"}".toByteArray()
    private val supplied = ByteArray(32) { it.toByte() }

    @Test fun browserHashIsSigned() {
        assertArrayEquals(supplied, browser.clientDataHash(supplied, clientData))
    }

    @Test fun browserWithoutHashGetsLocalHash() {
        assertArrayEquals(WebAuthn.sha256(clientData), browser.clientDataHash(null, clientData))
    }

    @Test fun malformedBrowserHashIsRefused() {
        for (size in listOf(0, 31, 33, 64)) {
            assertThrows(SecurityException::class.java) { browser.clientDataHash(ByteArray(size), clientData) }
        }
    }

    @Test fun nativeAppHashIsIgnored() {
        assertArrayEquals(WebAuthn.sha256(clientData), app.clientDataHash(supplied, clientData))
        assertArrayEquals(WebAuthn.sha256(clientData), app.clientDataHash(null, clientData))
    }
}
