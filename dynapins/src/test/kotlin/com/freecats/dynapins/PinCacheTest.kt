package com.freecats.dynapins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinCacheTest {

    private val now = 1_800_000_000L
    private val pins = setOf("pin")

    @Test
    fun validPinsAreReturnedBeforeExpiry() {
        val entry = CachedPins(pins, exp = now + 1, iat = now)
        assertEquals(pins, pinsValidAt(entry, now))
    }

    @Test
    fun expiredPinsYieldNothing() {
        val entry = CachedPins(pins, exp = now - 1, iat = now - 3600)
        assertNull(pinsValidAt(entry, now))
    }

    @Test
    fun pinsExpiringNowYieldNothing() {
        val entry = CachedPins(pins, exp = now, iat = now - 3600)
        assertNull(pinsValidAt(entry, now))
    }

    @Test
    fun missingEntryYieldsNothing() {
        assertNull(pinsValidAt(null, now))
    }

    @Test
    fun refreshWindowIsOneThirdOfLifetime() {
        assertEquals(2400L, refreshWindowSeconds(iat = now, exp = now + 7200))
    }

    @Test
    fun refreshWindowIsAtLeastOneMinute() {
        assertEquals(60L, refreshWindowSeconds(iat = now, exp = now + 90))
        assertEquals(60L, refreshWindowSeconds(iat = now, exp = now))
    }

    @Test
    fun refreshWindowIsAtMostOneDay() {
        assertEquals(86_400L, refreshWindowSeconds(iat = now, exp = now + 30L * 86_400L))
    }

    @Test
    fun refreshNeededWithoutPins() {
        assertTrue(needsRefresh(null, now))
    }

    @Test
    fun refreshNeededWhenExpired() {
        val entry = CachedPins(pins, exp = now - 1, iat = now - 3600)
        assertTrue(needsRefresh(entry, now))
    }

    @Test
    fun refreshNotNeededOutsideWindow() {
        // 6000s lifetime, 2000s window, 3000s left.
        val entry = CachedPins(pins, exp = now + 3000, iat = now - 3000)
        assertFalse(needsRefresh(entry, now))
    }

    @Test
    fun refreshNeededInsideWindow() {
        // 4000s lifetime, 1333s window, 1000s left.
        val entry = CachedPins(pins, exp = now + 1000, iat = now - 3000)
        assertTrue(needsRefresh(entry, now))
    }

    @Test
    fun periodicRefreshIsDueBeforeAnySuccess() {
        assertTrue(periodicRefreshDue(lastRefreshAt = null, now = now))
    }

    @Test
    fun periodicRefreshIsDueAfterOneDay() {
        assertFalse(periodicRefreshDue(lastRefreshAt = now - 23 * 3600, now = now))
        assertTrue(periodicRefreshDue(lastRefreshAt = now - 25 * 3600, now = now))
    }
}
