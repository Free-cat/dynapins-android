package com.freecats.dynapins

import java.io.IOException

/**
 * Thrown when pinning rejects a connection (leaf pin mismatch, missing pinset, or missing TLS).
 * Extends [IOException] so OkHttp treats it as a network failure for the call.
 */
class PinningException(message: String) : IOException(message)
