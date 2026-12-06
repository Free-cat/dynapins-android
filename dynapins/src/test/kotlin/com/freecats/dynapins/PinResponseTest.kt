package com.freecats.dynapins

import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PinResponseTest {

    @Test
    fun readsBodyWithinCap() {
        assertEquals("""{"jws":"eyJ"}""", readPinResponseBody("""{"jws":"eyJ"}""".toResponseBody()))
    }

    @Test
    fun acceptsBodyExactlyAtCap() {
        val text = "x".repeat(MAX_PIN_RESPONSE_BYTES.toInt())
        assertEquals(text.length, readPinResponseBody(text.toResponseBody()).length)
    }

    @Test
    fun rejectsBodyWithDeclaredLengthOverCap() {
        val text = "x".repeat(MAX_PIN_RESPONSE_BYTES.toInt() + 1)
        assertThrows(PinningException::class.java) {
            readPinResponseBody(text.toResponseBody())
        }
    }

    @Test
    fun rejectsChunkedBodyOverCap() {
        val body = object : ResponseBody() {
            override fun contentType() = null
            override fun contentLength(): Long = -1L
            override fun source(): BufferedSource =
                Buffer().writeUtf8("x".repeat(MAX_PIN_RESPONSE_BYTES.toInt() + 1))
        }
        assertThrows(PinningException::class.java) { readPinResponseBody(body) }
    }

    @Test
    fun rejectsMissingBody() {
        assertThrows(PinningException::class.java) { readPinResponseBody(null) }
    }
}
