package com.freecats.dynapins

import com.nimbusds.jose.JWSAlgorithm
import com.nimbusds.jose.JWSHeader
import com.nimbusds.jose.crypto.ECDSASigner
import com.nimbusds.jwt.JWTClaimsSet
import com.nimbusds.jwt.SignedJWT
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.interfaces.ECPrivateKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import java.util.Date

internal object TestJws {

    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC")
            .apply { initialize(ECGenParameterSpec("secp256r1")) }
            .generateKeyPair()

    fun spki(keyPair: KeyPair): String =
        Base64.getEncoder().encodeToString(keyPair.public.encoded)

    fun sign(
        keyPair: KeyPair,
        domain: String,
        pins: List<String>,
        iat: Long,
        exp: Long,
        kid: String? = Spki.keyId(spki(keyPair)),
    ): String {
        val header = JWSHeader.Builder(JWSAlgorithm.ES256).apply {
            if (kid != null) keyID(kid)
        }.build()
        val claims = JWTClaimsSet.Builder()
            .claim("domain", domain)
            .claim("pins", pins)
            .claim("ttl_seconds", (exp - iat).toInt())
            .issueTime(Date(iat * 1000))
            .expirationTime(Date(exp * 1000))
            .build()
        val jwt = SignedJWT(header, claims)
        jwt.sign(ECDSASigner(keyPair.private as ECPrivateKey))
        return jwt.serialize()
    }
}
