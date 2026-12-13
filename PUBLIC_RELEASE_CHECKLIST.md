# Public release checklist – YT Flow 0.9.9

## A. Prepare official Gradle Wrapper

### Windows

1. Extract the source ZIP.
2. Double-click `PREPARE-PUBLIC-RELEASE.bat`.
3. It downloads the official Wrapper JAR from Gradle release commit `2ba2e7612d71111c28a471d1c68e0a7bf8605a7c` and checks SHA-256 `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`.
4. It then runs `gradlew.bat --version`; this downloads Gradle 9.9.4 and verifies distribution SHA-256 `b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b`.
5. Continue only if it prints Gradle 9.9.4 and exits successfully.

### macOS / Linux

1. Run `./scripts/install-verified-gradle-wrapper.sh` from the project root.
2. Run `./gradlew --version` and confirm Gradle 9.9.4.

## B. Build and test

1. Open the project root (the folder containing `settings.gradle.kts`) in Android Studio.
2. Allow Gradle Sync to finish.
3. Build the APK.
4. Test: Start feed, search, ordinary video playback, Made-for-Kids fallback, mini-player, centered Play/Pause, 10-second seek buttons, auto-hide controls, background playback, fullscreen and quality selection.
5. Verify the app can be installed as an update over the previous test build. This requires the same signing key.

## C. Check repository contents

- Confirm `gradle/wrapper/GradleWrapperMain.java` was removed by the preparation script.
- Confirm `gradle/wrapper/gradle-wrapper.jar` is the official Wrapper JAR with SHA-256 `621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8`.
- Confirm `gradle/wrapper/gradle-wrapper.properties` pins Gradle 9.9.4 and the checksum above.
- Confirm there is no `local.properties`, signing key, password, `.env`, or generated APK/AAB in the source tree.
- Keep the `LICENSE`, `LICENSE-NOTES.md`, `THIRD_PARTY_NOTICES.md`, and Apache license text.

## D. Publish on GitHub

1. Upload the contents of the prepared project folder to the public `YT-Flow` repository.
2. Commit with message `Publish YT Flow 0.9.9 source`.
3. Wait for the GitHub Actions Gradle Wrapper validation to pass.
4. Build and test the APK from the same source revision.
5. Create a GitHub Release with tag `v0.9.9`, title `YT Flow 0.9.9 – Test build`, and mark it as a pre-release.
6. Attach the tested APK and its SHA-256 text file to the Release. Do not commit the APK into the source repository.

Do not publish if wrapper validation, Gradle sync, APK build, or the on-device smoke test fails.
