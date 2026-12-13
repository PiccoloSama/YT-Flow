# YT Flow 0.9.9 (test build)

Unofficial experimental Android video player. This repository contains the complete source tree for the tested **0.9.9** build. It is not affiliated with YouTube, Google, Flow, or NewPipe.

[Polska instrukcja](README_PL.md) · [Security notes](SECURITY.md) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Changelog](CHANGELOG.md)

## Features in 0.9.9

- YouTube video discovery feed with thumbnails, titles, channel names and metadata.
- Media3 playback with background playback and a compact in-app mini-player.
- On-video Play/Pause, 10-second backward/forward controls, and auto-hiding playback controls.
- Video quality selection and fullscreen playback.
- Made-for-Kids fallback using the unofficial `ANDROID_KIDS` InnerTube client, followed by the Flow-style `TV_TIZEN` fallback.
- On-device playback diagnostics for troubleshooting.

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
3. Run the `app` configuration on an Android device/emulator.
4. To create a test APK, choose **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. Test the app before attaching the APK to a GitHub Release.

The application ID is `pl.ytflow.app`; the app version is `0.9.9` (versionCode `29`). To install updates over an existing installation, they must be signed with the same signing key. Never commit signing keys or passwords to this repository.

## Network and privacy notes

YT Flow contacts YouTube/Google endpoints to retrieve public video information and media streams. The TV_TIZEN fallback may send transformed signature and `n` values to the public PipePipe decoder API. The app does not ask users to enter a YouTube password; diagnostic reports are designed not to include signed media URLs, cookies, or request headers. See [SECURITY.md](SECURITY.md) for limitations.

## Licensing

The project is distributed under **GNU GPL v3.0**. It uses NewPipe Extractor (`GPL-3.0-or-later`) and contains adapted GPL-3.0 fallback/DASH logic from Flow. Third-party dependencies and source provenance are listed in [LICENSE-NOTES.md](LICENSE-NOTES.md) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). Read these before redistributing binaries.

## Test status

The 0.9.9 APK was built and tested by the project maintainer on an Android emulator/device. The source-publication preparation changes only build tooling and documentation; they still need a clean Gradle Sync and APK rebuild before publishing a release asset.
