# YT Flow 0.9.9 – playback controls test

Build the project in Android Studio and test the following on a physical Android device:

1. Open a normal video and confirm the center Play/Pause button is visible initially.
2. Tap the left on-video control. Playback should jump back exactly 10 seconds (not the Media3 default seek increment).
3. Tap the right on-video control. Playback should jump forward exactly 10 seconds and not seek past a known media duration.
4. Start playback and do not touch the screen. The overlay controls should disappear after about four seconds.
5. Tap the video while the overlay is hidden. Controls should reappear.
6. Tap Play/Pause and use the volume slider. Recent interaction should restart the auto-hide timer.
7. Pause the video. Controls should remain visible while paused.
8. Confirm the bottom-left Play/Pause and volume controls, quality dialog, fullscreen, Home feed, mini-player, Android Kids fallback, and background audio/video behavior remain unchanged.

The project version is 0.9.9 (versionCode 29). A local full Android build must be completed before publishing a release APK.
