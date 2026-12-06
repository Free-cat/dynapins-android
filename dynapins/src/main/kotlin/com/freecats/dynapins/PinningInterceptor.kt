package com.freecats.dynapins

import okhttp3.Interceptor
import okhttp3.Response
import java.security.cert.X509Certificate

/**
 * OkHttp **network** interceptor that pins the leaf certificate by SPKI.
 *
 * It runs after the TLS handshake (so the platform trust manager has already validated the chain,
 * hostname and expiry) and before the request body is written, so a MITM never receives app data.
 * Authorization is leaf-strict: only the leaf certificate's **Pin** is checked.
 *
 * On a missing pin set or a pin mismatch, [onRefreshNeeded] is invoked once for the failed
 * request so the SDK can re-fetch pins in the background. The request itself still fails; there
 * is no transparent retry, and the caller's next request uses the refreshed pins.
 */
internal class PinningInterceptor(
    private val policy: PinningPolicy,
    private val pinsetProvider: (pattern: String) -> Set<String>?,
    private val observeOnly: () -> Boolean,
    private val onEvent: (PinningEvent) -> Unit,
    private val onRefreshNeeded: () -> Unit = {},
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val host = request.url.host
        val pattern = policy.match(host) ?: return chain.proceed(request)

        val leaf = chain.connection()?.handshake()?.peerCertificates?.firstOrNull() as? X509Certificate
        if (leaf == null) {
            onEvent(PinningEvent.Failure(host, PinningFailureReason.TLS_FAILURE))
            throw PinningException("no TLS certificate for configured host $host")
        }

        val leafPin = Spki.pin(leaf)
        val pins = pinsetProvider(pattern)
        val reason = when {
            pins.isNullOrEmpty() -> PinningFailureReason.NO_PINSET
            pins.contains(leafPin) -> null
            else -> PinningFailureReason.PIN_MISMATCH
        }

        if (reason == null) {
            onEvent(PinningEvent.Success(host))
            return chain.proceed(request)
        }

        onEvent(PinningEvent.Failure(host, reason))
        // Missing or stale pins are recoverable by fetching; a refresh cannot fix a missing
        // handshake, so TLS failures do not trigger one.
        onRefreshNeeded()
        if (observeOnly()) return chain.proceed(request)
        throw PinningException("pinning rejected $host (${reason.name.lowercase()})")
    }
}
