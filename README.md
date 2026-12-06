# Dynapins Android

<p align="center">
  <strong>Dynamic TLS certificate pinning for Android with signed, rotatable pin sets.</strong>
</p>

<p align="center">
  <a href="https://kotlinlang.org"><img src="https://img.shields.io/badge/Kotlin-2.0-purple.svg" alt="Kotlin"></a>
  <a href="https://developer.android.com"><img src="https://img.shields.io/badge/Android-6.0%2B-lightgrey.svg" alt="Android"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="License"></a>
  <a href="https://central.sonatype.com/artifact/com.freecats/dynapins"><img src="https://img.shields.io/maven-central/v/com.freecats/dynapins.svg" alt="Maven Central"></a>
</p>

---

Dynapins fetches **signed** pin sets from your backend, verifies them with an ES256 public key
shipped in the app, and pins the TLS leaf certificate with OkHttp. Pins can be rotated server-side
without publishing a new app build, while a compromised service or network still cannot inject
pins: every set must verify against a trust anchor compiled into the app.

## Features

- 🔐 **Signed pin sets** — ES256 JWS verified with Nimbus JOSE + JWT
- 📌 **Leaf-strict SPKI pinning** — `base64(SHA-256(SPKI))` of the leaf certificate only
- 🔑 **Multi-key rotation** — selects the anchor by JWS `kid`, falls back to trying the set
- 💾 **JWS at rest** — only the signed token is stored; every read re-verifies it
- ⏪ **Anti-rollback** — rejects a pin set whose `iat` is older than the last verified one
- ⏳ **Expiry-aware** — expired pins are withheld, so they can never authorize a connection
- 🔄 **Coalesced refresh** — at most one refresh is queued/in flight, and pins refresh early
- 🧯 **Fail-closed** — a configured host without a valid pin never reaches the network
- 🧪 **Observe-only** — DEBUG builds can log mismatches without blocking (never in release)
- 📦 **Small footprint** — OkHttp and Nimbus only, consumer ProGuard rules included

## Installation

```kotlin
// build.gradle.kts
dependencies {
    implementation("com.freecats:dynapins:0.3.0")
}
```

Requires Android 6.0 (API 23) or newer, Kotlin 2.0, and OkHttp 4.12 (pulled transitively).

## Quick start

```kotlin
import com.freecats.dynapins.Configuration
import com.freecats.dynapins.DynamicPinning

// Once, from Application.onCreate() or your DI container.
DynamicPinning.initialize(
    context,
    Configuration(
        signingPublicKeys = listOf(BuildConfig.PINNING_PUBLIC_KEY), // base64 SPKI, ES256
        serviceUrl = "https://pins.example.com/v1/pins",
        domains = listOf("api.example.com", "cdn.example.com"),
    ),
)

// Use this client for pinned traffic.
val client = DynamicPinning.session()

client.newCall(Request.Builder().url("https://api.example.com/feed").build())
    .execute()
    .use { response -> /* ... */ }
```

Add the permission:

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

## How it works

1. On startup the SDK loads any stored JWS for each configured domain and re-verifies it. If no
   valid stored set exists, the bundled fallback token is verified and applied to **memory only**
   (never persisted, and it does not lower the anti-rollback marker).
2. It fetches `GET {serviceUrl}?domain={domain}`, verifies the ES256 signature and claims
   (`domain`, `pins`, `iat`, `exp`), and stores the **JWS**, not the pins. A pin response larger
   than 64 KiB is rejected before parsing.
3. Every request through `DynamicPinning.session()` runs a network interceptor that hashes the
   leaf certificate's SPKI and compares it with the verified pin set.
4. If the host is configured but no valid pin set exists — including when the cached set has
   **expired** — the request fails with `PinningException` instead of falling back to normal TLS
   validation.
5. `session()` starts a background refresh when any configured domain has no pins, expired pins,
   or pins inside the last third of their lifetime (clamped to 1 minute – 24 hours). Concurrent
   refresh requests are coalesced into a single run.

```
app ──▶ OkHttp ──▶ TLS handshake (platform validation) ──▶ Dynapins interceptor ──▶ network
                                                               │
                                      leaf SPKI hash ∈ verified pins? ── no ──▶ fail closed
```

Only the **leaf** certificate is pinned. The chain is still validated by the platform trust
manager and hostname verifier first; pinning is an additional authorization check, never a
replacement for certificate validation.

## Key rotation

Ship the next key before the server starts signing with it:

```kotlin
DynamicPinning.initialize(
    context,
    Configuration(
        signingPublicKeys = listOf(currentKey, nextKey),
        serviceUrl = "https://pins.example.com/v1/pins",
        domains = listOf("api.example.com"),
    ),
)
```

Each JWS carries a `kid` = first 8 hex characters of `SHA-256(SPKI DER)`, the same value the
server publishes at `/.well-known/dsp-signing-keys`. A matching `kid` is authoritative; an
unknown or absent `kid` falls back to trying every configured key. Retire the old key in a later
release once the fleet trusts the new one.

When the server rotates the certificate but the app still holds the old pin, a request fails with
`PinningException` (`PIN_MISMATCH`). That failure triggers a background pin refresh; the failed
request still surfaces to the caller, and there is **no transparent retry**. Requests made after
the refresh completes use the new pins and succeed without restarting the app. A missing pin set
(`NO_PINSET`) triggers the same refresh.

## Offline / fallback pins

Bundle a JSON object in `app/src/main/assets/PinsFallback.json` mapping a configured host to
a signed compact JWS:

```json
{
  "api.example.com": "eyJhbGciOiJFUzI1NiIsImtpZCI6...",
  "cdn.example.com": "eyJhbGciOiJFUzI1NiIsImtpZCI6..."
}
```

Fallback tokens are verified exactly like network responses. A tampered or expired token is
ignored, so the fallback cannot weaken the trust model.

The fallback is applied in memory only: it is never written to storage, so it cannot overwrite a
newer stored set, and it never advances or lowers the `iat` anti-rollback marker. This means an
older bundled token can still provide pins on an offline cold start after a newer stored token has
expired. Only concrete hosts can be pinned; wildcard keys in `PinsFallback.json` are ignored.

Pin responses from the service are capped at **64 KiB**; a larger body is rejected without being
parsed.

## Observability

```kotlin
DynamicPinning.setObservabilityHandler { event ->
    when (event) {
        is PinningEvent.Success -> analytics.pinOk(event.host)
        is PinningEvent.Failure -> analytics.pinFailed(event.host, event.reason)
    }
}
```

`PinningFailureReason` is one of `PIN_MISMATCH`, `NO_PINSET`, `TLS_FAILURE`. Events contain the
host and a reason only — never pins, tokens, or key material.

For a staged rollout, DEBUG builds can log instead of blocking:

```kotlin
DynamicPinning.setObserveOnly(true) // ignored in release builds
```

## Building and testing

```bash
./gradlew :dynapins:assembleDebug :dynapins:testDebugUnitTest
./gradlew :dynapins:lintDebug
```

The unit tests cover JWS verification (including tampering, expiry, wildcard claims and `kid`
selection), anti-rollback, fallback behaviour, expiry-aware caching, the refresh window, SPKI
hashing, the 64 KiB response cap, and the interceptor security gate over a real TLS handshake
with MockWebServer. They run on the JVM and need no emulator.

## Publishing

`./gradlew :dynapins:publishToMavenLocal` verifies the artifact locally. Publishing to Maven
Central uses the [Vanniktech Maven Publish](https://vanniktech.github.io/gradle-maven-publish-plugin/)
plugin and the Central Portal:

```bash
./gradlew :dynapins:publishToMavenCentral \
  -PsigningInMemoryKey="$(base64 -i signing.gpg)" \
  -PsigningInMemoryKeyId="$SIGNING_KEY_ID" \
  -PsigningInMemoryKeyPassword="$SIGNING_PASSWORD"
```

Provide the Central Portal credentials via `~/.gradle/gradle.properties` or the
`ORG_GRADLE_PROJECT_mavenCentralUsername` / `ORG_GRADLE_PROJECT_mavenCentralPassword`
environment variables. Signing properties use the standard Vanniktech names
(`signingInMemoryKey`, `signingInMemoryKeyId`, `signingInMemoryKeyPassword`).
Tagging `v0.3.0` runs `.github/workflows/release.yml`, which publishes the release.

## Related projects

- [Dynapins Server](https://github.com/Free-cat/dynapins-server) — Go backend that signs pin sets
- [Dynapins iOS](https://github.com/Free-cat/dynapins-ios) — Swift SDK (zero dependencies)

## Security

Please report vulnerabilities through
[GitHub private security advisories](https://github.com/Free-cat/dynapins-android/security/advisories/new),
not a public issue. See [SECURITY.md](SECURITY.md).

## License

MIT — see [LICENSE](LICENSE).
