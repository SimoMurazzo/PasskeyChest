package app.passkeychest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IdleTrackerTest {
    private val events = mutableListOf<String>()
    private val tracker = IdleTracker(onBusy = { events += "busy" }, onIdle = { events += "idle" })

    @Test fun reportsOnlyWhenTheCountLeavesAndReturnsToZero() {
        assertTrue(tracker.idle)
        tracker.acquire() // the sign-in screen
        tracker.acquire() // an icon fetch it started
        assertFalse(tracker.idle)
        tracker.release()
        assertEquals(listOf("busy"), events) // one user left: still busy, no exit scheduled
        tracker.release()
        assertEquals(listOf("busy", "idle"), events)
        assertTrue(tracker.idle)
    }

    @Test fun becomingBusyAgainIsReportedSoAPendingExitCanBeCancelled() {
        tracker.acquire(); tracker.release()
        tracker.acquire()
        assertEquals(listOf("busy", "idle", "busy"), events)
        assertFalse(tracker.idle)
    }

    @Test fun unbalancedReleaseIsRefused() {
        assertThrows(IllegalStateException::class.java) { tracker.release() }
    }
}
