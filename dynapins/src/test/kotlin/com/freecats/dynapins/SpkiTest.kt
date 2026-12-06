package com.freecats.dynapins

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class SpkiTest {

    @Test
    fun pinIsBase64Sha256OfSpkiDer() {
        val keyPair = TestJws.newKeyPair()
        val spkiDer = keyPair.public.encoded
        val expected = Base64.getEncoder()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(spkiDer))
        assertEquals(expected, Spki.pin(spkiDer))
    }

    @Test
    fun kidIsFirstEightHexOfSha256() {
        val keyPair = TestJws.newKeyPair()
        val spki = TestJws.spki(keyPair)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(Base64.getDecoder().decode(spki))
        val expected = digest.take(4).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        assertEquals(expected, Spki.keyId(spki))
    }

    @Test
    fun invalidSpkiYieldsNullKid() {
        assertNull(Spki.keyId("!!!not-base64!!!"))
    }
}
