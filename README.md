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

1. The SDK starts automatically when your debug app launches. It reads the app's own logcat output and also sends the structured logs you write with the `Trace` API.
2. It sends every line over a loopback socket (`127.0.0.1` only, nothing leaves the device), after proving which app it is (see [Authentication](#authentication)).
3. The viewer app receives logs from every connected app and lets you search, filter, save and export them.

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
    id("org.codirex.trace") version "1.1.0"
}
```

The plugin adds `trace-sdk` to `debugImplementation` for you. Applying it to anything other than an Android application module fails the build with a clear message.

*Option B: plain dependency*

```kotlin
dependencies {
    debugImplementation("org.codirex.trace:trace-sdk:1.1.0")
}
```

**3. Run your debug build.** Open the viewer and your logs appear. No code changes needed.

> Authentication, ANR detection and structured logs (below) need SDK 1.1.0 or newer, together with a viewer of the same generation. A viewer with authentication turned on rejects older SDKs and says so in its log list, so update both.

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

### Structured logs

Attach key-values to a log and they show up as fields in the viewer, searchable and included in exports:

```kotlin
Trace.i("Cart", "Item added", "sku", sku, "qty", 2, "total", 19.99)
Trace.e("Checkout", "Payment failed", "orderId", id, "code", error.code)
```

`Trace.v/d/i/w/e(tag, message, key, value, ...)` take alternating keys and values. For a map, use `Trace.log(priority, tag, message, fields)`.

The line is also written to logcat as `Item added  {sku=A1, qty=2, total=19.99}`, so Android Studio still shows it, and the viewer does not show it twice. Pass `mirrorToLogcat = false` to `Trace.log(...)` to keep a log out of logcat. In builds where the SDK is not running (release builds), these calls do nothing.

### Timber

Timber's `DebugTree` already works: its output goes to logcat and the SDK reads it. If you want Timber logs to go through the Trace API instead, plant `TraceTree` (needs Timber in your app; the SDK does not depend on it):

```kotlin
Timber.plant(TraceTree())        // like DebugTree: logcat and the viewer
Timber.plant(TraceTree(false))   // the viewer only, nothing in logcat
```

### Crashes and ANRs

A crash stack trace is recognised from plain logcat (every `AndroidRuntime` error line, and native `Fatal signal` lines). For ANRs the SDK runs a small watchdog: when the main thread does not respond for about 5 seconds, it logs one `TraceANR` error with the main thread's stack trace. The viewer marks both kinds of lines and has a **Crash/ANR** filter.

### Authentication

The viewer only accepts connections that carry a token. The SDK asks the viewer for it before connecting; the viewer hands a token only to debuggable apps, and only for the package that is asking (it takes the caller's identity from Android, not from the request). A token is `HMAC-SHA256(secret, package name)` with a random secret kept in the viewer's private storage. This stops another app on the device from streaming logs under your app's name or flooding the viewer.

Every connection is also rate limited (3,000 lines per second, bursts up to 6,000) and a single frame can't exceed 128K characters.

## Viewer features

- Real-time log stream from every connected app at once, with per-level counts
- Search across tag, message, fields and app, optionally as a **regular expression**
- Filter by level, by app, by **tag** (only these, or never these), and show only crashes and ANRs
- Hidden tags are remembered between launches; **saved filters** store a whole filter under a name
- Quick level, Crash/ANR and per-app chips under the search bar
- **Pause** and resume the live list without losing logs
- **History**: logs are saved in sessions (30 sessions, 400,000 lines at most). Open an old session, export it or delete it, or turn saving off
- Log details sheet (time, PID/TID, app, message, fields) with copy and one-tap tag shortcuts
- Auto-scroll with a "jump to latest" button
- Export and share logs as a `.txt` file
- Keeps up to 50,000 logs in memory, trimming the oldest
- Light and dark themes, with text colors checked for WCAG AA contrast, and screen reader labels

## Requirements

| Component | Requirement |
| --- | --- |
| SDK | Android 5.0+ (API 21), Java 17 |
| Viewer app | Android 6.0+ (API 23) |
| Gradle plugin | An Android application module (AGP), JDK 17+ |

## Wire protocol

One JSON object per line (UTF-8, `\n` terminated). The viewer listens on `127.0.0.1:47631`.

```json
{"type":"hello","protocol":2,"package":"com.example.app","pid":1234,"sdk":"1.1.0","token":"...","device":"Google Pixel 9","api":36}
{"type":"log","ts":1760000000000,"pid":1234,"tid":1234,"level":4,"tag":"MyTag","msg":"Hello"}
{"type":"log","ts":1760000000001,"pid":1234,"tid":1234,"level":4,"tag":"Cart","msg":"Item added","fields":{"sku":"A1","qty":"2"}}
```

The first frame on a connection is `hello` and identifies the app; it must arrive within a few seconds and carry the token obtained from the viewer's `org.codirex.trace.viewer.token` content provider (`call` method `get_token`). Every following frame is a `log`, optionally with a `fields` object of string key-values.

## Releases

- **SDK and Gradle plugin:** published to [Maven Central](https://central.sonatype.com/artifact/org.codirex.trace/trace-sdk). They always share one version, because the plugin adds the SDK at its own version.
- **Viewer app:** a signed APK attached to every [GitHub Release](https://github.com/codirex/codirex-trace/releases).

Versions follow [Semantic Versioning](https://semver.org). Releases are cut from git tags: `lib-vX.Y.Z` for the SDK and plugin, `app-vX.Y.Z` for the viewer app.

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for how to build the project, submit changes and cut a release.

## License

Apache License 2.0. See [LICENSE](LICENSE).

Copyright 2026 Ahmed Masoud.
