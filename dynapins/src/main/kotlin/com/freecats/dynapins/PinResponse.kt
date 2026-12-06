package com.freecats.dynapins

import okhttp3.ResponseBody

/** Hard cap for a pin-service response body: 64 KiB. */
internal const val MAX_PIN_RESPONSE_BYTES = 64L * 1024L

/**
 * Reads the pin-response [body] in full, refusing anything larger than [maxBytes].
 *
 * The cap is enforced while reading, not only from `Content-Length`, so a chunked or otherwise
 * mis-declared response cannot stream an unbounded body into memory.
 */
internal fun readPinResponseBody(
    body: ResponseBody?,
    maxBytes: Long = MAX_PIN_RESPONSE_BYTES,
): String {
    if (body == null) throw PinningException("empty pin response")
    if (body.contentLength() > maxBytes) {
        throw PinningException("pin response exceeds $maxBytes bytes")
    }
    val source = body.source()
    if (source.request(maxBytes + 1)) {
        throw PinningException("pin response exceeds $maxBytes bytes")
    }
    return source.readUtf8()
}
