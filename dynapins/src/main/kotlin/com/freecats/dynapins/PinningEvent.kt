package com.freecats.dynapins

/** A pinning verdict reported through the observability hook. Host + reason only, no secrets. */
sealed class PinningEvent {
    data class Success(val host: String) : PinningEvent()
    data class Failure(val host: String, val reason: PinningFailureReason) : PinningEvent()
}

enum class PinningFailureReason { PIN_MISMATCH, NO_PINSET, TLS_FAILURE }
