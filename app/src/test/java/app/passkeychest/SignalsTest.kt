package app.passkeychest

import app.passkeychest.crypto.PasskeyAlgorithm
import app.passkeychest.provider.certificatesOf
import app.passkeychest.vault.PasskeyEntry
import app.passkeychest.vault.Signal
import app.passkeychest.vault.SignalChange
import app.passkeychest.vault.SignalEvent
import app.passkeychest.vault.SignalSender
import app.passkeychest.vault.recent
import app.passkeychest.vault.signalEvents
import app.passkeychest.vault.applySignal
import app.passkeychest.vault.signalChanges
import app.passkeychest.vault.singleLine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalsTest {
    private val unknown = "androidx.credentials.SIGNAL_UNKNOWN_CREDENTIAL_STATE_REQUEST_TYPE"
    private val allAccepted = "androidx.credentials.SIGNAL_ALL_ACCEPTED_CREDENTIALS_REQUEST_TYPE"
    private val userDetails = "androidx.credentials.SIGNAL_CURRENT_USER_DETAILS_STATE_REQUEST_TYPE"

    private fun entry(id: Int, rp: String = "a.example", user: Int = 9, label: String? = null, hardware: Boolean = false) = PasskeyEntry(
        byteArrayOf(id.toByte()), rp, null, byteArrayOf(user.toByte()), "alice", "Alice", PasskeyAlgorithm.ES256,
        1L, 2L, byteArrayOf(7), label, backupEligible = !hardware, hardware = hardware, prfUsed = true, backedUp = true,
    )
    private fun accepted(vararg ids: Int, rp: String = "a.example", user: Int = 9) =
        Signal.AllAccepted(rp, byteArrayOf(user.toByte()), ids.map { byteArrayOf(it.toByte()) })
    private fun details(name: String, displayName: String) = Signal.UserDetails("a.example", byteArrayOf(9), name, displayName)
    private fun List<PasskeyEntry>.hiddenIds() = filter { it.hidden }.map { it.credentialId[0].toInt() }

    @Test fun parsesTheThreeSignals() {
        val u = Signal.parse(unknown, """{"rpId":"a.example","credentialId":"AQI"}""") as Signal.Unknown
        assertArrayEquals(byteArrayOf(1, 2), u.credentialId)
        val a = Signal.parse(allAccepted, """{"rpId":"a.example","userId":"CQ==","allAcceptedCredentialIds":["AQ","Ag"]}""") as Signal.AllAccepted
        assertArrayEquals(byteArrayOf(9), a.userId)
        assertEquals(listOf(1, 2), a.credentialIds.map { it.single().toInt() })
        val d = Signal.parse(userDetails, """{"rpId":"a.example","userId":"CQ","name":"bob","displayName":""}""") as Signal.UserDetails
        assertEquals("bob" to "", d.name to d.displayName)
        assertEquals(0, (Signal.parse(allAccepted, """{"rpId":"a.example","userId":"CQ","allAcceptedCredentialIds":[]}""") as Signal.AllAccepted).credentialIds.size)
    }

    @Test fun refusesWhatIsNotAWellFormedSignal() {
        assertNull(Signal.parse("androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL", """{"rpId":"a.example","credentialId":"AQ"}"""))
        assertNull(Signal.parse(unknown, "not json"))
        assertNull(Signal.parse(unknown, """{"rpId":"a.example"}"""))
        assertNull(Signal.parse(unknown, """{"rpId":"a.example","credentialId":"***"}"""))
        assertNull(Signal.parse(unknown, """{"rpId":1,"credentialId":"AQ"}"""))
        assertNull(Signal.parse(allAccepted, """{"rpId":"a.example","userId":"CQ"}"""))
        assertNull(Signal.parse(allAccepted, """{"rpId":"a.example","userId":"CQ","allAcceptedCredentialIds":[1]}"""))
        assertNull(Signal.parse(userDetails, """{"rpId":"a.example","userId":"CQ","name":null,"displayName":"x"}"""))
        assertNull(Signal.parse(unknown, """{"rpId":"a.example","credentialId":"AQ","x":"${"y".repeat(Signal.MAX_JSON)}"}"""))
    }

    @Test fun anUnknownPasskeyIsHiddenAndNothingElse() {
        val all = listOf(entry(1), entry(2), entry(1, rp = "b.example"))
        val after = applySignal(all, Signal.Unknown("a.example", byteArrayOf(1)), 50)
        assertTrue(after[0].hidden)
        assertEquals(50L, after[0].rejectedAt)
        assertSame(all[1], after[1])
        assertSame(all[2], after[2])
        assertSame(all, applySignal(all, Signal.Unknown("a.example", byteArrayOf(3)), 50))
    }

    @Test fun theAcceptedListHidesAndShowsEveryPasskeyOfTheAccount() {
        val all = listOf(entry(1), entry(2, label = "Alice (old)"), entry(3, hardware = true), entry(4, user = 8), entry(5, rp = "b.example"))
        val one = applySignal(all, accepted(1), 50)
        assertEquals(listOf(2, 3), one.hiddenIds())
        assertEquals(listOf(1), applySignal(one, accepted(2, 3), 60).hiddenIds())
        assertEquals(emptyList<Int>(), applySignal(one, accepted(1, 2, 3), 60).hiddenIds())
        assertEquals(listOf(1, 2, 3), applySignal(all, accepted(), 50).hiddenIds())
    }

    @Test fun aRepeatedSignalChangesNothing() {
        val all = applySignal(listOf(entry(1), entry(2)), accepted(1), 50)
        assertSame(all, applySignal(all, accepted(1), 60))
        assertEquals(50L, all[1].rejectedAt)
        val renamed = applySignal(all, details("bob", "Bob"), 60)
        assertSame(renamed, applySignal(renamed, details("bob", "Bob"), 70))
    }

    @Test fun offeringAgainHoldsUntilTheSiteAcceptsThePasskey() {
        val kept = listOf(entry(1).withRejection(50, keptByUser = true))
        assertFalse(kept[0].hidden)
        assertSame(kept, applySignal(kept, accepted(), 60))
        assertSame(kept, applySignal(kept, Signal.Unknown("a.example", byteArrayOf(1)), 60))
        val listed = applySignal(kept, accepted(1), 70)
        assertNull(listed[0].rejectedAt)
        assertTrue(applySignal(listed, accepted(), 80)[0].hidden)
    }

    @Test fun accountNamesFollowTheSiteButNotTheUsersOwnName() {
        val all = listOf(entry(1), entry(2, label = "Work"), entry(3, label = "Alice (old)"), entry(4, label = "Alice (vecchia)"), entry(5, user = 8))
        val after = applySignal(all, details("bob", "Bob"), 50)
        assertEquals(listOf("bob", "bob", "bob", "bob", "alice"), after.map { it.userName })
        assertEquals(listOf(null, "Work", "Bob (old)", "Bob (vecchia)", null), after.map { it.label })
        assertSame(all[4], after[4])
    }

    @Test fun aBlankNameIsIgnoredAndABlankDisplayNameClears() {
        val p = applySignal(listOf(entry(1)), details(" ", ""), 50).single()
        assertEquals("alice", p.userName)
        assertNull(p.userDisplayName)
        assertEquals(Signal.MAX_NAME, applySignal(listOf(entry(1)), details("x".repeat(999), ""), 50).single().userName.length)
    }

    /** Every copy keeps the other fields, whichever one it changes. */
    @Test fun changingOneThingKeepsTheRest() {
        val p = entry(1, label = "Work").withRejection(50, keptByUser = true)
        for (c in listOf(p.withLastUsed(2), p.withLabel("Work"), p.withBackedUp(), p.withAccount("alice", "Alice"))) {
            assertEquals(50L, c.rejectedAt)
            assertTrue(c.keptByUser && c.prfUsed && c.backedUp && c.backupEligible && !c.hardware)
            assertEquals(listOf<Any?>("Work", "alice", "Alice", 1L, 2L, "a.example"), listOf(c.label, c.userName, c.userDisplayName, c.createdAt, c.lastUsedAt, c.rpId))
            assertArrayEquals(p.sealedSecret, c.sealedSecret)
        }
        assertTrue(entry(1, hardware = true).withRejection(50, keptByUser = false).hardware)
    }

    @Test fun onlyWhatChangesWhatIsOfferedOrShownIsReported() {
        val all = listOf(entry(1), entry(2), entry(3, user = 8))
        val hidden = applySignal(all, accepted(2), 50)
        assertEquals(listOf(1), signalChanges(all, hidden).map { assertTrue(it is SignalChange.Hidden); it.passkey.credentialId[0].toInt() })
        // Repeated: nothing changed, nothing to tell.
        assertEquals(0, signalChanges(hidden, applySignal(hidden, accepted(2), 60)).size)
        // Accepted again.
        val back = applySignal(hidden, accepted(1, 2), 70)
        assertTrue(signalChanges(hidden, back).single() is SignalChange.ShownAgain)
        // Renamed: every passkey of the account, with the name it had.
        val renamed = signalChanges(all, applySignal(all, details("bob", "Bob"), 80))
        assertEquals(listOf("Alice", "Alice"), renamed.map { (it as SignalChange.Renamed).oldName })
        assertEquals(listOf("Bob", "Bob"), renamed.map { it.passkey.accountName })
    }

    @Test fun aChangeOfTheUserNameAloneIsReportedToo() {
        // The list shows the display name, but the sign-in prompt shows the user name.
        val all = listOf(entry(1))
        val change = signalChanges(all, applySignal(all, details("mallory", "Alice"), 50)).single() as SignalChange.Renamed
        assertEquals(listOf("alice", "mallory"), listOf(change.oldName, change.newName))
        assertEquals("Alice", change.passkey.accountName)
    }

    @Test fun aRenameOfBothNamesKeepsBoth() {
        val all = listOf(entry(1))
        val both = signalChanges(all, applySignal(all, details("mallory", "Bob"), 50)).single() as SignalChange.Renamed
        assertEquals(listOf("Alice", "Bob", "alice", "mallory"), listOf(both.oldName, both.newName, both.oldUserName, both.newUserName))
        // The display name alone: no user name to add.
        val display = signalChanges(all, applySignal(all, details("alice", "Bob"), 50)).single() as SignalChange.Renamed
        assertEquals(listOf(null, null), listOf(display.oldUserName, display.newUserName))
        // No display name before or after: the name shown is the user name, so it isn't repeated.
        val plain = listOf(PasskeyEntry(byteArrayOf(2), "a.example", null, byteArrayOf(9), "alice", null, PasskeyAlgorithm.ES256, 1L, 2L, byteArrayOf(7)))
        val user = signalChanges(plain, applySignal(plain, details("mallory", ""), 50)).single() as SignalChange.Renamed
        assertEquals(listOf("alice", "mallory", null, null), listOf(user.oldName, user.newName, user.oldUserName, user.newUserName))
        // Kept in the log, and read back.
        val event = signalEvents(listOf(both), SignalSender("com.android.chrome", null), 50).single()
        val read = SignalEvent.fromJson(org.json.JSONObject(event.toJson().toString()))!!
        assertEquals(listOf("alice", "mallory"), listOf(read.oldUserName, read.newUserName))
    }

    @Test fun namesFromASignalAreOneLineWithoutDirectionControls() {
        assertEquals("Alice Smith", singleLine("  Alice\n\tSmith\u2028 "))
        assertEquals("evil.example", singleLine("\u202Eelpmaxe.live\u202C".reversed()))
        assertEquals("abc", singleLine("a\u200Fb\u2066c\u2069"))
        // Joiners that scripts and emoji need stay.
        assertEquals("می\u200Cخواهم", singleLine("می\u200Cخواهم"))
        val renamed = applySignal(listOf(entry(1)), details("bob\nrequested by app com.bank", "Bob\u202E"), 50).single()
        assertEquals(listOf("bob requested by app com.bank", "Bob"), listOf(renamed.userName, renamed.userDisplayName))
    }

    @Test fun changesAreKeptWithTheirSenderForSevenDays() {
        val all = listOf(entry(1), entry(2, label = "Work"))
        val chrome = SignalSender("com.android.chrome", "https://login.a.example")
        val hidden = applySignal(all, accepted(1), 50)
        val events = signalEvents(signalChanges(all, hidden), chrome, 50) +
            signalEvents(signalChanges(hidden, applySignal(hidden, details("bob", "Bob"), 60)), SignalSender("com.example.app", null), 60)
        // Hidden: the passkey named "Work". Renamed: the account, once for its two passkeys.
        assertEquals(listOf("hidden", "renamed"), events.map { it.kind.key })
        assertEquals(listOf("Work", "Bob"), events.map { it.account })
        assertEquals(listOf(null, "Alice"), events.map { it.oldName })
        assertEquals(listOf("https://login.a.example", null), events.map { it.senderOrigin })
        assertEquals(listOf("com.android.chrome", "com.example.app"), events.map { it.senderPackage })

        // Saved and read back unchanged; an entry of an unknown kind is skipped.
        val read = events.map { SignalEvent.fromJson(org.json.JSONObject(it.toJson().toString()))!! }
        assertEquals(events.map { it.toJson().toString() }, read.map { it.toJson().toString() })
        assertNull(SignalEvent.fromJson(events[0].toJson().put("kind", "later")))

        val week = SignalEvent.KEPT_MS
        assertEquals(2, events.recent(50 + week - 1).size)
        assertEquals(listOf(60L), events.recent(50 + week).map { it.at })
        assertEquals(0, events.recent(60 + week).size)
    }

    @Test fun aPasskeyTheUserKeepsOfferingIsNotReported() {
        val kept = listOf(entry(1).withRejection(50, keptByUser = true))
        assertEquals(0, signalChanges(kept, applySignal(kept, accepted(), 60)).size)
        assertEquals(0, signalChanges(kept, applySignal(kept, accepted(1), 70)).size)
    }

    @Test fun theBundledListHasPlayServicesCertificates() {
        val list = java.io.File("src/main/res/raw/privileged_browsers.json").readText()
        val certs = certificatesOf(list, "com.google.android.gms")
        assertTrue(certs.isNotEmpty() && certs.all { it.size == 32 })
        assertEquals(0, certificatesOf(list, "com.example.other").size)
    }
}
