package com.freecats.dynapins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CryptoServiceTest {

    private val now = 1_800_000_000L
    private fun service() = CryptoService(clock = { now })
    private val keyPair = TestJws.newKeyPair()
    private val spki = TestJws.spki(keyPair)

    @Test
    fun verifiesValidJws() {
        val jws = TestJws.sign(keyPair, "api.example.com", listOf("p1", "p2"), now, now + 3600)
        val pinset = service().verify(jws, listOf(spki), "api.example.com")
        assertEquals("api.example.com", pinset.domain)
        assertEquals(listOf("p1", "p2"), pinset.pins)
    }

    @Test
    fun selectsKeyByKidFromSet() {
        val other = TestJws.newKeyPair()
        val otherSpki = TestJws.spki(other)
        val jws = TestJws.sign(other, "api.example.com", listOf("p"), now, now + 3600)
        val pinset = service().verify(jws, listOf(spki, otherSpki), "api.example.com")
        assertEquals(listOf("p"), pinset.pins)
    }

    @Test
    fun failsWithOnlyWrongKey() {
        val other = TestJws.newKeyPair()
        val jws = TestJws.sign(other, "api.example.com", listOf("p"), now, now + 3600)
        assertThrows(PinningException::class.java) {
            service().verify(jws, listOf(spki), "api.example.com")
        }
    }

    @Test
    fun rejectsTampered() {
        val jws = TestJws.sign(keyPair, "api.example.com", listOf("p"), now, now + 3600)
        val parts = jws.split(".")
        val tampered = parts[0] + "." + parts[1] + "x." + parts[2]
        assertThrows(PinningException::class.java) {
            service().verify(tampered, listOf(spki), "api.example.com")
        }
    }

    @Test
    fun rejectsExpired() {
        val jws = TestJws.sign(keyPair, "api.example.com", listOf("p"), now - 7200, now - 3600)
        assertThrows(PinningException::class.java) {
            service().verify(jws, listOf(spki), "api.example.com")
        }
    }

    @Test
    fun allowsExpiredForMarker() {
        val jws = TestJws.sign(keyPair, "api.example.com", listOf("p"), now - 7200, now - 3600)
        val pinset = service().verify(jws, listOf(spki), "api.example.com", allowExpired = true)
        assertEquals(now - 7200, pinset.iat)
    }

    @Test
    fun wildcardDomainMatches() {
        val jws = TestJws.sign(keyPair, "*.example.com", listOf("p"), now, now + 3600)
        val pinset = service().verify(jws, listOf(spki), "api.example.com")
        assertEquals("*.example.com", pinset.domain)
    }

    @Test
    fun rejectsWrongDomainWithDotBoundary() {
        val jws = TestJws.sign(keyPair, "*.example.com", listOf("p"), now, now + 3600)
        assertThrows(PinningException::class.java) {
            service().verify(jws, listOf(spki), "notexample.com")
        }
    }
}
