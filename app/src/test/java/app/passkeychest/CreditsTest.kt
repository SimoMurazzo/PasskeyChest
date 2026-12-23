package app.passkeychest

import app.passkeychest.ui.reflow
import org.junit.Assert.assertEquals
import org.junit.Test

class CreditsTest {
    @Test fun reflowJoinsLinesWithinParagraphsOnly() {
        val text = "MIT License\r\n\r\nPermission is hereby granted,\n   free of charge.\n\n\nTHE SOFTWARE IS\nPROVIDED \"AS IS\"\n"
        assertEquals("MIT License\n\nPermission is hereby granted, free of charge.\n\nTHE SOFTWARE IS PROVIDED \"AS IS\"", reflow(text))
    }
}
