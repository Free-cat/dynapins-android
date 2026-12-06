package com.freecats.dynapins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinsetLifecycleTest {

    private var now = 1_800_000_000L
    private val keyPair = TestJws.newKeyPair()
    private val spki = TestJws.spki(keyPair)

    private fun lifecycle(store: PinsetStore) =
        PinsetLifecycle(store, CryptoService(clock = { now }), listOf(spki), clock = { now })

    @Test
    fun acceptsAndReturnsVerifiedPinset() {
        val lc = lifecycle(InMemoryPinsetStore())
        val jws = TestJws.sign(keyPair, "api.example.com", listOf("p"), now, now + 3600)
        assertTrue(lc.accept("api.example.com", jws, now))
        val pinset = lc.verifiedPinset("api.example.com")
        assertNotNull(pinset)
        assertEquals(listOf("p"), pinset!!.pins)
    }

    @Test
    fun rejectsOlderIat() {
        val lc = lifecycle(InMemoryPinsetStore())
        val newer = TestJws.sign(keyPair, "api.example.com", listOf("new"), now, now + 3600)
        assertTrue(lc.accept("api.example.com", newer, now))
        val older = TestJws.sign(keyPair, "api.example.com", listOf("old"), now - 1000, now + 3600)
        assertFalse(lc.accept("api.example.com", older, now - 1000))
    }

    @Test
    fun markerSurvivesExpiry() {
        val lc = lifecycle(InMemoryPinsetStore())
        val expired = TestJws.sign(keyPair, "api.example.com", listOf("p"), now - 7200, now - 3600)
        assertTrue(lc.accept("api.example.com", expired, now - 7200))
        assertEquals(now - 7200, lc.lastVerifiedIat("api.example.com"))
        assertNull(lc.verifiedPinset("api.example.com"))
    }

    @Test
    fun rejectsTamperedStoredJws() {
        val store = InMemoryPinsetStore()
        store.save("api.example.com", "not.a.jws")
        val lc = lifecycle(store)
        assertNull(lc.verifiedPinset("api.example.com"))
        assertNull(lc.lastVerifiedIat("api.example.com"))
    }
}
