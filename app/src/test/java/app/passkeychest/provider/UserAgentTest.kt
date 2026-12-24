package app.passkeychest.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserAgentTest {
    /** Android's default format, so tools that parse it still find each field. */
    @Test fun userAgentKeepsAndroidsFormatWithPlaceholders() {
        val m = Regex("""^Dalvik/[\d.]+ \(Linux; U; Android ([^;]+); (.+) Build/([^)]+)\)$""").find(WellKnown.USER_AGENT)
        assertTrue("unexpected format: ${WellKnown.USER_AGENT}", m != null)
        assertEquals(listOf("14", "K", "UP1A.231005.007"), m!!.groupValues.drop(1))
    }
}
