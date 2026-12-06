# Changelog

All notable changes to the Dynapins Android SDK are documented here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the project
uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.3.0] - 2026-12-06

### Added

- OkHttp network interceptor with leaf-strict SPKI pinning.
- ES256 JWS verification with multi-key `kid` selection and a try-all fallback.
- Persistence of the signed JWS in `SharedPreferences`, re-verified on every load.
- Per-domain anti-rollback on `iat`.
- Bundled `PinsFallback.json` support for offline first launches.
- Observability hook (`PinningEvent`) and DEBUG-only observe-only mode.
- Consumer ProGuard rules, no core-library desugaring required (Okio handles Base64).
- JVM unit tests for crypto, lifecycle, policy and SPKI hashing.
- Tag-driven Maven Central release workflow.
- Configured `domains` must be concrete hosts; wildcard claims are still validated.

[Unreleased]: https://github.com/Free-cat/dynapins-android/compare/v0.3.0...HEAD
[0.3.0]: https://github.com/Free-cat/dynapins-android/releases/tag/v0.3.0
