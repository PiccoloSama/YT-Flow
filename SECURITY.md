# Security notes

YT Flow is an experimental, unofficial Android app. This repository has not undergone an independent professional security audit. A source review or a checksum match is not a guarantee that every build is vulnerability-free.

## Build-tool integrity

- The project pins the official Gradle 9.9.4 binary distribution at `https://services.gradle.org/distributions/gradle-9.9.4-bin.zip`.
- The published distribution SHA-256 is `b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b` and is recorded in `gradle/wrapper/gradle-wrapper.properties`.
- Before public source upload, run `PREPARE-PUBLIC-RELEASE.bat` (Windows) or `scripts/install-verified-gradle-wrapper.sh` (macOS/Linux).
- The preparation script downloads Gradle's official Wrapper JAR from the immutable Gradle release commit `2ba2e7612d71111c28a471d1c68e0a7bf8605a7c` and verifies the published Wrapper JAR SHA-256 `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8` before installing it.
- The official Wrapper then verifies the downloaded Gradle distribution. If either checksum fails, stop and do not publish.
- GitHub Actions runs Gradle Wrapper validation after the official Wrapper has been installed and committed.

## App permissions

The Android manifest requests only:

- `INTERNET` – YouTube metadata and media playback.
- `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK` – persistent media playback.
- `POST_NOTIFICATIONS` – playback notification on Android versions that require it.

The app does not request SMS, contacts, call logs, accessibility-service, or precise location permissions.

## Network behavior

- The app communicates with YouTube/Google endpoints for public search metadata and media streams.
- The TV_TIZEN fallback can send transformed media signature / `n` values to the public PipePipe decoder service (`https://api.pipepipe.dev/decoder`). It does not send a user's YouTube password or login cookies to that service.
- The `ANDROID_KIDS` client profile includes a public client API key used by the YouTube Kids Android client. It is embedded in the app source and is not a user's personal credential; YouTube may change or invalidate it.
- The diagnostic report is designed to omit signed media URLs, cookies, and request headers. Review any report before sharing it.

## Secrets and local files

Never commit signing keys (`*.jks`, `*.keystore`, `*.p12`, `*.pfx`), private keys, `keystore.properties`, `local.properties`, `.env` files, Google services credentials, passwords, or other private configuration. The repository `.gitignore` excludes common cases. Keep release-signing credentials backed up privately.

## Safe testing

Test APKs are provided at the user's own risk. Scan the final APK with reputable security tools and publish the exact source revision used to build it. Do not distribute an APK built from a different or unreviewed tree and label it as this release.
