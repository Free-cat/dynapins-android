package com.freecats.dynapins

/** Applies verified pin sets and enforces per-domain anti-rollback on `iat`. */
internal class PinsetLifecycle(
    private val store: PinsetStore,
    private val crypto: CryptoService,
    private val publicKeys: List<String>,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {

    /** Loads the stored JWS for [domain] and re-verifies it before trusting its pins. */
    fun verifiedPinset(domain: String): Pinset? {
        val key = normalize(domain)
        val jws = store.load(key) ?: return null
        return try {
            // Verify signature/claims even when expired, so a genuinely signed but expired set
            // keeps its anti-rollback marker; only its pins are withheld.
            val pinset = crypto.verify(jws, publicKeys, expectedDomain = key, allowExpired = true)
            if (pinset.exp <= clock()) null else pinset
        } catch (_: Exception) {
            // Tampered/invalid (signature, format, domain) — drop it.
            store.delete(key)
            null
        }
    }

    /** The last verified `iat` for [domain], even when its pin set has expired. */
    fun lastVerifiedIat(domain: String): Long? {
        val key = normalize(domain)
        val jws = store.load(key) ?: return null
        return try {
            crypto.verify(jws, publicKeys, expectedDomain = key, allowExpired = true).iat
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Verifies a bundled fallback JWS for [domain] without persisting it and without consulting
     * or advancing the anti-rollback marker.
     *
     * A fallback exists to survive a cold start with no network, so it must still be usable when
     * a newer — possibly now expired — set is stored. It is still fully verified (signature,
     * `exp`, and domain); an expired, tampered, or wrong-domain token yields `null`. Because it
     * is never stored, applying it cannot roll the marker back or overwrite fresher pins.
     */
    fun verifiedFallback(domain: String, jws: String): Pinset? {
        val key = normalize(domain)
        return try {
            crypto.verify(jws, publicKeys, expectedDomain = key)
        } catch (_: Exception) {
            null
        }
    }

    /** Persists a verified JWS unless its `iat` is older than the last verified marker. */
    fun accept(domain: String, jws: String, receivedIat: Long): Boolean {
        val key = normalize(domain)
        val storedIat = lastVerifiedIat(key)
        if (storedIat != null && receivedIat < storedIat) return false
        store.save(key, jws)
        return true
    }

    private fun normalize(d: String): String = d.trim().lowercase().trimEnd('.')
}
