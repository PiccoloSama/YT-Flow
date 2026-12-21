# YT Flow 0.9.40

Unofficial experimental Android video player built with Kotlin, Jetpack Compose, Media3/ExoPlayer and NewPipeExtractor. This repository contains the complete source tree for **0.9.40**. It is not affiliated with YouTube, Google, Flow, or NewPipe.

[Polska instrukcja](README_PL.md) · [Security notes](SECURITY.md) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Changelog](CHANGELOG.md)

## Features in 0.9.40

- Multi-representation local DASH playback (up to 2160p 4K with hardware-friendly codec priority `avc1 > vp09 > av01`) backed by Media3 `OkHttpDataSource` and a shared `SharedHttpClient` pool.
- Smart audio track selection (preferring original audio over AI auto-dubs) and manual audio track switching in player settings.
- Playback speed presets (`0.5x`–`2x`), double-tap ±10 s seek gestures, single-video loop, related videos ("Up next") with autoplay, and YouTube link/share intent handling (`ACTION_VIEW` / `ACTION_SEND`).
- Modular MVVM player architecture (`PlayerViewModel` + `StateFlow`), 29 JVM unit tests, R8/ProGuard `release` configuration, and GitHub Actions CI (`testDebugUnitTest` + `lintDebug`).

- YouTube video discovery feed with rotating discovery queries, thumbnails, titles, channel names and metadata.
- Media3 playback with background playback, a compact in-app mini-player and Android Picture-in-Picture. System PiP uses a video-only full-window PlayerView; dismissing the PiP window stops and clears the active media item.
- On-video Play/Pause, 10-second backward/forward controls, and auto-hiding playback controls.
- Video quality selection and fullscreen playback.
- Native InnerTube playback fallback tries `ANDROID_KIDS`, `VISIONOS`, an additional `ANDROID_VR` direct-format candidate, and `TV_TIZEN`.
- The WebView fallback uses the official YouTube IFrame Player API; version 0.9.21 fixed iframe sizing, and 0.9.22 keeps the same WebView alive in an in-app mini-player when the user presses Back. The mini-player provides play/pause, expand, and close controls.
- VISIONOS and ANDROID_VR requests retain their matching client User-Agent when Media3 fetches Googlevideo media; TV_TIZEN also carries its browser-family Origin/Referer/Sec-Fetch headers.
- The TV_TIZEN source identifier is normalized so the first-frame watchdog and fallback state recognize the final native client correctly.
- Progressive muxed MP4/WebM Kids streams are supported alongside separate adaptive video/audio tracks.
- Search pagination using NewPipe continuation pages.
- In-app playback diagnostics button, available even when audio plays but the video frame is missing; includes a fullscreen shortcut, Media3/surface snapshots, and WebView IFrame API events.
- The WebView mini-player is in-app only. Background playback and system PiP are not guaranteed for the embedded YouTube fallback.
- The direct-client ladder is an incremental extension only. The new ANDROID_VR candidate does not yet perform DroidGuard attestation, and this is not a port of Flow's full WEB/MWEB PO-token and SABR streaming subsystem.

## Build requirements

- Android Studio with Android SDK Platform 37 installed.
- JDK 17 or newer. Android Studio's bundled JBR is recommended.
- Internet access for Gradle and Maven dependency downloads.

The project uses Android Gradle Plugin 9.4.1 and is pinned to **Gradle 9.9.4**. AGP 9.4.x requires Gradle 9.6.0 or newer; Gradle 9.9.4 meets that minimum. The Gradle distribution SHA-256 is pinned in `gradle/wrapper/gradle-wrapper.properties`.

## One-time source preparation (Windows)

This source archive initially contains a temporary, source-included bootstrap so the archive can be opened before the official Wrapper is installed. Before uploading the source tree to a public repository:

1. Extract the ZIP to a normal folder (not inside a protected Windows system directory).
2. Double-click `PREPARE-PUBLIC-RELEASE.bat`.
3. The script downloads the official Gradle Wrapper JAR and launch scripts from the immutable Gradle release commit `2ba2e7612d71111c28a471d1c68e0a7bf8605a7c`. It verifies the JAR against the official published SHA-256 before replacing the temporary bootstrap.
4. The script then runs `gradlew.bat --version`. The official Wrapper downloads Gradle 9.9.4 and verifies the distribution SHA-256.
5. Continue only if the window reports success and shows Gradle 9.9.4.

Do not bypass a checksum failure. If preparation fails, do not upload the project to GitHub.

For macOS/Linux, run `./scripts/install-verified-gradle-wrapper.sh` and then `./gradlew --version`.

## Build the app in Android Studio

1. Open the project root (the folder containing `settings.gradle.kts`) using **File → Open**.
2. Wait for Gradle Sync to finish.
3. In **Build → Select Build Variant**, keep `app` on the `debug` variant for routine testing.
4. Select the device/emulator and press the green **Run ▶** button. Android Studio builds and installs `YT Flow Debug` (`pl.ytflow.app.debug`) automatically. It can sit alongside the normal `YT Flow` app; no release signing or uninstalling is required for each test.
5. Use the `release` variant only when preparing a public APK. A release update to `pl.ytflow.app` must be signed with the same release key as the previously installed release.

The public application ID is `pl.ytflow.app`; the app version is `0.9.27` (versionCode `47`). The debug variant has the separate application ID `pl.ytflow.app.debug` and launcher name `YT Flow Debug`. Never commit signing keys or passwords to this repository.

## Network and privacy notes

YT Flow contacts YouTube/Google endpoints to retrieve public video information and media streams. The TV_TIZEN fallback may send transformed signature and `n` values to the public PipePipe decoder API. The app does not ask users to enter a YouTube password; diagnostic reports are designed not to include signed media URLs, cookies, or request headers. See [SECURITY.md](SECURITY.md) for limitations.

## Licensing

The project is distributed under **GNU GPL v3.0**. It uses NewPipe Extractor (`GPL-3.0-or-later`) and contains adapted GPL-3.0 fallback/DASH logic from Flow. Third-party dependencies and source provenance are listed in [LICENSE-NOTES.md](LICENSE-NOTES.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Read these before redistributing binaries.

## Test status

This source package has not been built or device-tested in this environment. The WebView mini-player retention, resize behavior, and existing iframe fix must be compiled and tested on an Android device. Complete the one-time Wrapper preparation, run Gradle Sync, build the APK and test the requested changes before publishing a release asset. The native fallback is intended to keep playback inside the existing Media3 service, so the in-app mini-player, background playback and PiP can continue to use the same session; this still requires on-device verification.
