# Changelog

## 0.9.9 (29) – Center playback controls
- Added large centered Play/Pause control over the video surface.
- Added left and right on-video controls for exact 10-second backward/forward jumps.
- Controls auto-hide after four seconds of inactivity while playback is running and reappear on a video tap or control interaction.
- Kept the lower-left Play/Pause and volume controls, quality settings, fullscreen action, home feed, mini-player, diagnostics, background playback and Kids fallback.

## Public-source preparation (no app behavior change)
- Prepared an official Gradle Wrapper installation flow pinned to the Gradle 9.9.4 release.
- Added the official Gradle distribution SHA-256 and Wrapper JAR SHA-256 verification.
- Expanded secret/build-artifact exclusions, security notes, third-party notices and GitHub publication instructions.
- App version remains 0.9.9 (versionCode 29).



## 0.9.8 (28) – Public release preparation
- No intentional changes to playback or UI behavior from the 0.9.7 build.
- Added pinned Gradle distribution SHA-256 verification and the one-time official Wrapper installation flow.
- Added ignore rules for local files, generated APK/AAB files and signing material.

## 0.9.7 (27) – Mini-player
- Added a compact floating in-app mini-player when returning from the full player with Back.
- Keeps the live Media3 video frame visible in a draggable mini window.
- Adds play/pause, close, expand-to-full-player and playback progress controls.
- Keeps playback owned by PlaybackService so minimizing the player does not stop the stream.

## 0.9.6 (26) – Home feed
- Replaced the text-only Start screen with a YouTube discovery feed.
- Shows real video thumbnails, duration, title, short descriptions, channel avatars/names, view count and upload date.
- Adds category chips for Technologia, Rozrywka, Muzyka, Motoryzacja, Sport and Nauka.
- Caches each category locally for 10 minutes and adds manual refresh.

## 0.9.5 – Android Kids InnerTube fallback
- Added the ANDROID_KIDS InnerTube client (ID 18, version 7.36.1) before TV_TIZEN when NewPipe extraction fails.
- Requires a successful player response with both adaptive video and audio formats before selecting the Kids route; otherwise it falls back to TV_TIZEN.
- Made PipePipe player-transform lookup lazy for ANDROID_KIDS direct URLs; the Kids route no longer fails only because the external signature decoder is unavailable when no signature or `n` transform is needed.
- Added separate diagnostics for Kids playability status, reason, video/audio format availability, signature decoding, and `n` decoding.
- Stores the actual fallback client in playback state so Media3 startup retry/format rotation also works for ANDROID_KIDS streams.
- Bumped `versionCode` to 25 and `versionName` to `0.9.5`.

## 0.9.4 – On-device playback diagnostics
- Added in-app playback report, copy/share actions, and media-error instrumentation.
- Records NewPipe and TV_TIZEN extraction phases, Media3 states/errors, DASH setup and stream selection.
- Avoids logging signed media URLs, cookies and request headers.
- Bumped versionCode to 24 and versionName to 0.9.4.

## 0.9.3 – Flow-style progressive DASH fallback
- Ported Flow's single-representation progressive DASH manifest generation for TV_TIZEN adaptive video and audio formats.
- Parsed codec, bitrate, dimensions, frame rate, audio channel count, approximate duration, and YouTube init/index byte ranges from InnerTube formats.
- Media3 parses the generated in-memory MPD and loads byte ranges through DashMediaSource.
- Bumped `versionCode` to 23 and `versionName` to `0.9.3`.
