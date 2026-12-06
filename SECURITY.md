# Security Policy

## Reporting a vulnerability

Please **do not** open a public issue for a security problem. Use
[GitHub private security advisories](https://github.com/Free-cat/dynapins-android/security/advisories/new)
or email the maintainer listed in `build.gradle.kts`.

Include the affected version, a reproduction or proof of concept, and the impact you expect.
We aim to acknowledge reports within 3 business days.

## Scope

In scope:

- Signature verification or pin-match bypasses
- Pin-set rollback or replay
- Downgrade to default TLS validation for a configured host
- Secret leakage through logs, events or stored data

Out of scope:

- RASP/anti-tamper guarantees against a rooted device or a modified app binary
- Vulnerabilities in OkHttp, Nimbus, the platform TLS stack or the backend
- Denial of service against the pin service itself

## Design invariants

The SDK must fail closed. Any error while loading, verifying, or applying a pin set for a
configured host rejects the connection; it never falls back to unpinned TLS. JOSESwift-style
third-party verification is not used — this module verifies the ES256 signature itself and
rejects any algorithm other than `ES256`.

## Supported versions

The latest `0.x` release receives security fixes. Pre-release versions are unsupported.
