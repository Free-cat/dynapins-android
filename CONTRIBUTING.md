# Contributing to Dynapins Android

Thanks for helping improve Dynapins. This SDK is small on purpose: a pin set is trusted only if
its ES256 signature verifies against a key compiled into the app, and a configured host must
never fall back to unpinned TLS.

## Development setup

- JDK 17
- Android SDK with platform 35
- Gradle wrapper (`./gradlew`) — do not add a system Gradle dependency

```bash
./gradlew :dynapins:assembleDebug :dynapins:testDebugUnitTest
./gradlew :dynapins:lintDebug
```

All three must pass before a pull request is reviewed.

## Rules

- **Fail closed.** Never add a code path that skips pinning for a configured host on error.
- **No new runtime dependencies** unless discussed in an issue first. The only allowed runtime
  dependency is OkHttp; crypto uses Nimbus.
- **Verify, don't trust.** Anything read from disk, the network or an asset must be verified
  before use. Store signed material, not derived pins.
- **No secrets in logs.** Log hosts and reasons, never tokens, pins or key bytes.
- Keep the public API small and documented with KDoc.
- Add a JVM unit test for every behavior change. Tests must not need an emulator or network.

## Commit style

Conventional Commits (`feat:`, `fix:`, `test:`, `docs:`, `chore:`). Keep changes focused.

## Reporting bugs

Open an issue with the SDK version, Android API level, OkHttp version, and a minimal
reproduction. Security issues go through [SECURITY.md](SECURITY.md), not the issue tracker.

## License

By contributing you agree that your contribution is licensed under the MIT License.
