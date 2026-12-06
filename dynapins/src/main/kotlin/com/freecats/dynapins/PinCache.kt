package com.freecats.dynapins

/**
 * Verified pins for one configured domain, kept in memory only.
 *
 * [exp] is the JWS expiry (seconds since the epoch) and [iat] its issue time; both are needed to
 * gate the pins and to schedule a proactive refresh inside the last third of their lifetime.
 */
internal data class CachedPins(
    val pins: Set<String>,
    val exp: Long,
    val iat: Long,
)

private const val MIN_REFRESH_WINDOW_SECONDS = 60L
private const val MAX_REFRESH_WINDOW_SECONDS = 24L * 60L * 60L

/**
 * The pins that may authorize a connection at [now].
 *
 * Expired pins are withheld (the caller then sees no pin set and fails closed); they are never
 * treated as still valid just because they are cached.
 */
internal fun pinsValidAt(entry: CachedPins?, now: Long): Set<String>? =
    if (entry != null && entry.exp > now) entry.pins else null

/**
 * How long before expiry to start refreshing: one third of the token lifetime, clamped to
 * between one minute and one day.
 */
internal fun refreshWindowSeconds(iat: Long, exp: Long): Long =
    ((exp - iat) / 3).coerceIn(MIN_REFRESH_WINDOW_SECONDS, MAX_REFRESH_WINDOW_SECONDS)

/** True when no refresh has succeeded yet, or the last one is older than a day. */
internal fun periodicRefreshDue(lastRefreshAt: Long?, now: Long): Boolean =
    lastRefreshAt == null || now - lastRefreshAt >= 24L * 60L * 60L

/** True when a domain has no pins, expired pins, or pins close enough to expiry to re-fetch. */
internal fun needsRefresh(entry: CachedPins?, now: Long): Boolean {
    if (entry == null) return true
    if (entry.exp <= now) return true
    return entry.exp - now <= refreshWindowSeconds(entry.iat, entry.exp)
}
