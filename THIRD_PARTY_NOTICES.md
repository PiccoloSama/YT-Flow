# Third-party notices

YT Flow includes or depends on the following third-party projects. Their names and marks belong to their respective owners. This list covers direct runtime/build dependencies declared in the Gradle build; transitive dependencies may introduce additional notices.

| Component | Version in this project | License / notice |
|---|---:|---|
| NewPipe Extractor | 0.27.1 | GPL-3.0-or-later; https://github.com/TeamNewPipe/NewPipeExtractor |
| Android Gradle Plugin | 9.4.1 | Apache License 2.0; https://developer.android.com/build |
| Gradle | 9.9.4 | Apache License 2.0; https://gradle.org |
| AndroidX Activity Compose | 1.13.0 | Apache License 2.0; https://developer.android.com/jetpack/androidx |
| AndroidX Core | 1.19.1 | Apache License 2.0; https://developer.android.com/jetpack/androidx |
| Jetpack Compose BOM / UI / Foundation / Material 3 | 2026.12.00 BOM | Apache License 2.0; https://developer.android.com/jetpack/compose |
| AndroidX Media3 (ExoPlayer, DASH, HLS, UI, Session) | 1.11.1 | Apache License 2.0; https://developer.android.com/media/media3 |
| OkHttp | 5.5.1 | Apache License 2.0; https://square.github.io/okhttp/ |
| Coil | 3.6.3 | Apache License 2.0; https://coil-kt.github.io/coil/ |
| Kotlin Compose plugin | 2.5.0 | Apache License 2.0; https://kotlinlang.org/ |
| Kotlin Coroutines Android | 1.11.0 | Apache License 2.0; https://github.com/Kotlin/kotlinx.coroutines |
| Flow-Tube/Flow reference implementation | v3.0.5 and public main source (commit `8e572818aca03b4a9ba481d24354baacdd74421a`) | GPL-3.0; https://github.com/Flow-Tube/Flow |

The full Apache License 2.0 text is included at `LICENSES/Apache-2.0.txt`. The full GNU GPL version 3 text is included in the repository root as `LICENSE`.

The YT Flow TV_TIZEN/VISIONOS fallback and DASH manifest contain adaptations based on GPL-3.0 source and client-profile behavior from Flow. See `LICENSE-NOTES.md` for source-file links and provenance. The corresponding source for YT Flow modifications is provided in this repository.

This notice is not legal advice and may not list every transitive artifact. Before redistributing a release, review the dependency graph and each artifact's license metadata.


For the 0.9.20 Android VR direct-client profile and its position after VISIONOS, YT Flow consults the public Flow-Tube/Flow GPL-3.0 implementation, particularly `app/src/main/java/io/github/aedev/flow/innertube/models/YouTubeClient.kt` and `app/src/main/java/io/github/aedev/flow/player/stream/ClientLadder.kt`: https://github.com/Flow-Tube/Flow. YT Flow implements its own request/response path. This does not include Flow's full WEB/MWEB PO-token attestation or SABR player implementation.
