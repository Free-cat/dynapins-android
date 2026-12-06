package com.freecats.dynapins

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.crypto.ECDSAVerifier
import com.nimbusds.jwt.SignedJWT
import java.security.KeyFactory
import java.security.interfaces.ECPublicKey
import java.security.spec.X509EncodedKeySpec
import okio.ByteString.Companion.decodeBase64

/**
 * Verifies incoming JWS pin sets: ES256 signature, `exp`/`iat`, domain, and `kid`-based key
 * selection across a set of trust anchors.
 */
internal class CryptoService(
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {

    fun verify(
        jws: String,
        publicKeys: List<String>,
        expectedDomain: String?,
        allowExpired: Boolean = false,
    ): Pinset {
        val signed = try {
            SignedJWT.parse(jws)
        } catch (e: Exception) {
            throw PinningException("invalid JWS: ${e.message}")
        }
        if (signed.header.algorithm != JWSAlgorithm.ES256) {
            throw PinningException("JWS algorithm must be ES256")
        }

        val candidates = publicKeys.mapNotNull { key ->
            val publicKey = ecPublicKey(key) ?: return@mapNotNull null
            Candidate(Spki.keyId(key), publicKey)
        }
        if (candidates.isEmpty()) throw PinningException("no usable signing public key")

        val headerKid = signed.header.keyID
        val selected = if (headerKid != null) candidates.firstOrNull { it.kid == headerKid } else null
        // A matching kid is authoritative (fail-closed); otherwise try the trusted set.
        val toTry = if (selected != null) listOf(selected) else candidates

        var verified = false
        for (candidate in toTry) {
            try {
                if (signed.verify(ECDSAVerifier(candidate.publicKey))) {
                    verified = true
                    break
                }
            } catch (_: Exception) {
                // try the next candidate
            }
        }
        if (!verified) throw PinningException("JWS signature verification failed")

        val claims = signed.jwtClaimsSet
        val domain = claims.getStringClaim("domain") ?: throw PinningException("missing domain claim")
        val pins = claims.getStringListClaim("pins") ?: emptyList()
        val iat = (claims.issueTime ?: throw PinningException("missing iat")).time / 1000
        val exp = (claims.expirationTime ?: throw PinningException("missing exp")).time / 1000
        val ttl = (claims.getClaim("ttl_seconds") as? Number)?.toLong() ?: 0L

        val now = clock()
        if (!allowExpired && exp <= now) throw PinningException("JWS expired")
        if (iat > now + CLOCK_SKEW_SECONDS) throw PinningException("JWS iat too far in the future")
        if (expectedDomain != null && !domainMatches(expectedDomain.lowercase(), domain.lowercase())) {
            throw PinningException("domain mismatch: expected=$expectedDomain actual=$domain")
        }
        if (pins.isEmpty()) throw PinningException("empty pinset")

        return Pinset(domain = domain, pins = pins, iat = iat, exp = exp, ttlSeconds = ttl)
    }

    private fun ecPublicKey(spkiBase64: String): ECPublicKey? = try {
        val der = spkiBase64.decodeBase64()?.toByteArray() ?: return null
        KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(der)) as? ECPublicKey
    } catch (_: Exception) {
        null
    }

    private data class Candidate(val kid: String?, val publicKey: ECPublicKey)

    companion object {
        private const val CLOCK_SKEW_SECONDS = 300L

        /** Exact match, or a `*.example.com` pattern matching exactly one extra label. */
        fun domainMatches(expected: String, actual: String): Boolean {
            if (expected == actual) return true
            if (!actual.startsWith("*.")) return false
            val suffix = actual.substring(2)
            if (suffix.isEmpty() || !expected.endsWith(".$suffix")) return false
            val prefix = expected.dropLast(suffix.length + 1)
            return prefix.isNotEmpty() && !prefix.contains(".")
        }
    }
}
