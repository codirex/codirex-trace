# Contributing to Codirex Trace

Thanks for helping out! This guide covers how to build the project, how to send changes, and how releases are made.

## Project layout

| Module | What it is |
| --- | --- |
| `trace-sdk` | Android library embedded in debug builds. Reads logcat and streams it to the viewer |
| `trace-gradle-plugin` | Gradle plugin (`org.codirex.trace`) that adds the SDK to `debugImplementation` |
| `app` | The viewer app that receives, shows, filters and exports the logs |

The SDK and the viewer share the wire format in `org.codirex.trace.sdk.protocol.Protocol`. If you change it, bump `Protocol.VERSION`. The viewer turns away SDKs that don't authenticate (protocol 1) unless `ALLOW_LEGACY_CLIENTS` in `TraceService` is switched on, so a change that older SDKs can't speak needs a deliberate decision, and a release order: SDK first, then the viewer.

## Building

You need JDK 17 (JDK 21 if you run lint, whose parser needs the Java 21 API) and the Android SDK. The Gradle wrapper does the rest.

```bash
./gradlew :app:assembleDebug              # viewer app
./gradlew :trace-sdk:assembleRelease      # SDK
./gradlew :trace-gradle-plugin:build      # Gradle plugin
./gradlew publishToMavenLocal             # try the SDK + plugin from mavenLocal()
```

Local builds use the dev versions in `gradle.properties` (`VERSION_NAME`, `APP_VERSION_NAME`). Real versions come from git tags, so don't edit them to release.

To sign the release APK locally, put these in `~/.gradle/gradle.properties` (never in the repo):

```properties
CODIREX_STORE_FILE=/path/to/release.jks
CODIREX_STORE_PASSWORD=...
CODIREX_KEY_ALIAS=...
CODIREX_KEY_PASSWORD=...
```

## Tests

```bash
./gradlew :trace-sdk:testDebugUnitTest :app:testDebugUnitTest
```

They run on the JVM, no device needed:

- **SDK:** the wire protocol (round trips, field limits, the hello frame), the logcat parser, the de-duplication of lines the Trace API mirrors to logcat, the frame buffer, and the link to the viewer (hello and token, ordered delivery, dropping the oldest frames while the viewer is away, reconnecting) against a fake viewer on localhost.
- **Viewer:** the filters (levels, apps, tags, hidden tags, plain and regex search, crash/ANR, saved filters), crash and ANR detection, the per-connection rate limiter and the fields JSON.

What they can't cover is anything that needs Android itself (the token provider, the service, the database, the screens): check those on a device.

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) runs the unit tests, builds the debug APK and runs lint on every push and pull request, and attaches the debug APK to the run.

When you fix a bug in code the tests cover, add a test that fails without the fix.

## Sending changes

1. Fork the repo and create a branch from `main`.
2. Keep each pull request focused on one change.
3. Match the existing style: Java 17, small classes, comments that explain *why*.
4. Run the unit tests, and try the change on a real device or emulator: run an app with the SDK and check the logs reach the viewer.
5. Open a pull request describing what changed and why. Screenshots help for UI changes.

For bugs, please include your Android version, device, and the SDK and viewer versions.

## Versioning

The project uses [Semantic Versioning](https://semver.org) and **git tags are the source of truth**. There are two independent version lines:

| Tag | Releases | Where |
| --- | --- | --- |
| `lib-vX.Y.Z` | `trace-sdk` + `trace-gradle-plugin` (always the same version) | Maven Central |
| `app-vX.Y.Z` | Viewer app | GitHub Releases |

The workflow reads the version from the tag name, so there is nothing to bump in the code. The SDK reports the same version at runtime through `BuildConfig.SDK_VERSION`, and the app's `versionCode` is derived from its version (`MAJOR*1,000,000 + MINOR*1,000 + PATCH`).

## Releasing (maintainers)

Merge your changes into `main`, then push a tag on the commit you want to release:

```bash
# SDK + Gradle plugin -> Maven Central
git tag lib-v1.2.0
git push origin lib-v1.2.0

# Viewer app -> GitHub Release with a signed APK
git tag app-v1.0.1
git push origin app-v1.0.1
```

[`.github/workflows/release.yml`](.github/workflows/release.yml) does the rest:

- `lib-v*` signs and publishes both artifacts to Maven Central and releases them automatically.
- `app-v*` builds a signed APK and creates the GitHub Release with the APK, its SHA-256 and auto-generated notes. If you already created the release from the GitHub UI, it just attaches the APK.
- The tagged commit must be on `main`, and the tag must look like `lib-v1.2.3` or `app-v1.2.3`.

Maven Central versions are immutable, so a published version can never be replaced. If something is wrong, fix it and release the next version.

### One-time setup

1. **Maven Central namespace.** Verify the namespace that matches `GROUP` in `gradle.properties` at [central.sonatype.com](https://central.sonatype.com). Using `org.codirex.*` requires proving you own the matching domain. Otherwise use an `io.github.<user>` namespace.
2. **GPG key.** Create a key and publish its public part to a keyserver such as `keys.openpgp.org`.
3. **Android keystore.** The one you sign the viewer app with.
4. **GitHub secrets**, under Settings → Secrets and variables → Actions:

| Secret | Value |
| --- | --- |
| `MAVEN_CENTRAL_USERNAME` | Central Portal user-token username |
| `MAVEN_CENTRAL_PASSWORD` | Central Portal user-token password |
| `SIGNING_KEY` | Armored private GPG key: `gpg --armor --export-secret-keys <KEY_ID>` |
| `SIGNING_KEY_PASSWORD` | Passphrase of that GPG key |
| `KEYSTORE_BASE64` | The keystore, base64-encoded: `base64 -w0 release.jks` |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Key alias |
| `KEY_PASSWORD` | Key password |

## License

By contributing, you agree that your contributions are licensed under the [Apache License 2.0](LICENSE).
