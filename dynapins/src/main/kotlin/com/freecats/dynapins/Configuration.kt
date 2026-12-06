package com.freecats.dynapins

/**
 * Configuration for [DynamicPinning].
 *
 * @param signingPublicKeys Trust anchors — one or more Base64 SPKI ES256 public keys. The client
 *   selects the key by the JWS `kid` and falls back to trying the set when the `kid` is unknown.
 * @param serviceUrl Base URL of the Dynapins pin service (e.g. `https://pins.example.com/v1/pins`).
 * @param domains Domains or wildcard patterns to pin (e.g. `api.example.com`, `*.cdn.example.com`).
 */
data class Configuration(
    val signingPublicKeys: List<String>,
    val serviceUrl: String,
    val domains: List<String>,
) {
    init {
        require(signingPublicKeys.isNotEmpty()) { "signingPublicKeys must not be empty" }
        require(serviceUrl.isNotBlank()) { "serviceUrl must not be blank" }
        require(domains.isNotEmpty()) { "domains must not be empty" }
    }
}
