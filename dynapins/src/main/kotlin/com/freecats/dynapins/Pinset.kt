package com.freecats.dynapins

/** A verified pin set for one configured domain. */
internal data class Pinset(
    val domain: String,
    val pins: List<String>,
    val iat: Long,
    val exp: Long,
    val ttlSeconds: Long,
)
