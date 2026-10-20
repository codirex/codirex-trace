# Codirex Trace

[![Maven Central](https://img.shields.io/maven-central/v/org.codirex.trace/trace-sdk?label=Maven%20Central)](https://central.sonatype.com/artifact/org.codirex.trace/trace-sdk)
[![Latest app release](https://img.shields.io/github/v/release/codirex/codirex-trace?filter=app-v*&label=viewer%20app)](https://github.com/codirex/codirex-trace/releases/latest)
[![Release workflow](https://github.com/codirex/codirex-trace/actions/workflows/release.yml/badge.svg)](https://github.com/codirex/codirex-trace/actions/workflows/release.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)

**Live logcat for Android, right on the device.** Add one Gradle plugin to your app and its logs stream in real time to a dedicated viewer app running on the same phone or tablet. No USB cable, no `adb`, no computer.

It is handy when you build directly on a device (for example with Code On The Go), and works just as well next to Android Studio.

## How it works

```
┌─────────────────────────┐   127.0.0.1:47631    ┌──────────────────────────┐
│  Your app (debug build) │  ── JSON lines ───►  │  Codirex Trace Viewer    │
│  trace-sdk reads logcat │      (TCP, local)    │  foreground service + UI │
└─────────────────────────┘                      └──────────────────────────┘
```

1. The SDK starts automatically when your debug app launches and reads the app's own logcat output.
2. It sends every line over a loopback socket (`127.0.0.1` only, nothing leaves the device).
3. The viewer app receives logs from every connected app and lets you search, filter and export them.

## Modules

| Module | Artifact | What it is |
| --- | --- | --- |
| `trace-sdk` | `org.codirex.trace:trace-sdk` | Android library that streams logcat to the viewer |
| `trace-gradle-plugin` | `org.codirex.trace:trace-gradle-plugin` (plugin id `org.codirex.trace`) | Adds the SDK to your debug builds with one line |
| `app` | `org.codirex.trace.viewer` | The viewer app. Download the APK from [Releases](https://github.com/codirex/codirex-trace/releases) |

## Quick start

**1. Install the viewer.** Download the latest `CodirexTrace-<version>.apk` from [Releases](https://github.com/codirex/codirex-trace/releases) and install it.

**2. Add Codirex Trace to your app.** Pick one option.

*Option A: Gradle plugin (recommended)*

```kotlin
// settings.gradle.kts
pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}
```

```kotlin
// app/build.gradle.kts
plugins {
    id("com.android.application")
    id("org.codirex.trace") version "1.0.0"
}
```

The plugin adds `trace-sdk` to `debugImplementation` for you. Applying it to anything other than an Android application module fails the build with a clear message.

*Option B: plain dependency*

```kotlin
dependencies {
    debugImplementation("org.codirex.trace:trace-sdk:1.0.0")
}
```

**3. Run your debug build.** Open the viewer and your logs appear. No code changes needed.

## SDK details

- **Debug builds only.** The SDK checks `FLAG_DEBUGGABLE` and stays disabled otherwise, so it is inert even if it ever ends up in a release APK.
- **Zero code.** A `ContentProvider` starts the SDK before `Application.onCreate()`.
- **Manual control** (optional):

  ```java
  Trace.start(context);      // normally not needed
  Trace.stop();
  boolean running = Trace.isRunning();
  ```

- **Resilient.** If the viewer is not up yet, the SDK buffers up to 5,000 lines (oldest dropped first) and keeps reconnecting, then delivers them once the viewer is available.
- **Wakes the viewer.** The SDK tries to start the viewer's background service itself. If Android blocks a background start, open the viewer once manually.
- **Quiet by design.** Lines tagged `CodirexTrace` (the SDK's own diagnostics) are never forwarded.

## Viewer features

- Real-time log stream from every connected app at once
- Full-text search across tag, message and app
- Filter by log level and by app
- Log details sheet (time, PID/TID, app, message) with copy message / copy full log
- Auto-scroll with a "jump to latest" button
- Export and share logs as a `.txt` file
- Keeps up to 50,000 logs in memory, trimming the oldest

## Requirements

| Component | Requirement |
| --- | --- |
| SDK | Android 5.0+ (API 21), Java 17 |
| Viewer app | Android 6.0+ (API 23) |
| Gradle plugin | An Android application module (AGP), JDK 17+ |

## Wire protocol

One JSON object per line (UTF-8, `\n` terminated). The viewer listens on `127.0.0.1:47631`.

```json
{"type":"hello","protocol":1,"package":"com.example.app","pid":1234,"sdk":"1.0.0","device":"Google Pixel 9","api":36}
{"type":"log","ts":1760000000000,"pid":1234,"tid":1234,"level":4,"tag":"MyTag","msg":"Hello"}
```

The first frame on a connection is `hello` and identifies the app. Every following frame is a `log`.

## Releases

- **SDK and Gradle plugin:** published to [Maven Central](https://central.sonatype.com/artifact/org.codirex.trace/trace-sdk). They always share one version, because the plugin adds the SDK at its own version.
- **Viewer app:** a signed APK attached to every [GitHub Release](https://github.com/codirex/codirex-trace/releases).

Versions follow [Semantic Versioning](https://semver.org). Releases are cut from git tags: `lib-vX.Y.Z` for the SDK and plugin, `app-vX.Y.Z` for the viewer app.

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for how to build the project, submit changes and cut a release.

## License

Apache License 2.0. See [LICENSE](LICENSE).

Copyright 2026 Ahmed Masoud.
