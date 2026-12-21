# Next step – YT Flow 0.9.29

Version 0.9.29 is a focused system PiP correction based on 0.9.28.

- PiP now renders a video-only, full-window Media3 PlayerView attached to the existing service MediaController. It does not scale the normal app screen and its small in-app player card into the PiP window.
- PiP uses `RESIZE_MODE_FIT` to show the full decoded frame within the aspect ratio calculated by Media3.
- Dismissing the system PiP window stops playback and clears the active media item. Tapping the PiP window to return to the app does not stop playback.
- Stream extraction and the YouTube WebView fallback were not modified.

A full Android Gradle build and on-device verification are still required. Test a normal 16:9 video, a portrait video, opening and returning from PiP, and dismissing PiP while checking that playback really stops.
