package com.freecats.dynapins

import java.security.cert.X509Certificate
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString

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
    fun pin(spkiDer: ByteArray): String = spkiDer.toByteString().sha256().base64()

    /** The JWS `kid` for a Base64 SPKI key: the first 8 hex chars of SHA-256(SPKI DER). */
    fun keyId(spkiBase64: String): String? = try {
        spkiBase64.decodeBase64()?.sha256()?.hex()?.take(8)
    } catch (_: Exception) {
        null
    }
}
