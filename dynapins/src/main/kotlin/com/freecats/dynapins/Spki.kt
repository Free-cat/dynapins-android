package com.freecats.dynapins

import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Base64

/** SPKI hashing and key-id helpers. */
internal object Spki {

    /**
     * The **Pin** for a certificate: `base64(SHA256(SPKI))`.
     *
     * [java.security.PublicKey.getEncoded] returns the X.509 SubjectPublicKeyInfo DER — the same
     * bytes the Go server hashes with `x509.MarshalPKIXPublicKey`.
     */
    fun pin(certificate: X509Certificate): String = pin(certificate.publicKey.encoded)

    /** The **Pin** for raw SPKI DER bytes: `base64(SHA256(spkiDer))`. */
    fun pin(spkiDer: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(spkiDer)
        return Base64.getEncoder().encodeToString(digest)
    }

    /** The JWS `kid` for a Base64 SPKI key: the first 8 hex chars of SHA-256(SPKI DER). */
    fun keyId(spkiBase64: String): String? = try {
        val der = Base64.getDecoder().decode(spkiBase64)
        val digest = MessageDigest.getInstance("SHA-256").digest(der)
        digest.take(4).joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    } catch (_: Exception) {
        null
    }
}
