# Uwagi licencyjne

YT Flow korzysta z NewPipe Extractor v0.27.1, biblioteki udostępnianej na licencji GPL-3.0-or-later. Projekt zawiera również implementację zapasowej ścieżki ekstrakcji TV_TIZEN opracowaną na podstawie publicznego kodu i opisu działania Flow (Flow-Tube/Flow, licencja GPL-3.0):

- https://github.com/Flow-Tube/Flow
- https://github.com/Flow-Tube/Flow/blob/v3.0.5/app/src/main/java/io/github/aedev/flow/player/stream/TizenStreamResolver.kt
- https://github.com/Flow-Tube/Flow/blob/v3.0.5/app/src/main/java/io/github/aedev/flow/player/stream/InnerTubeVideoStreamExtractor.kt

Dekodowanie podpisów i parametru `n` wykorzystuje publiczne API dekodera PipePipe: https://api.pipepipe.dev/decoder. W tym celu adresy podpisanych strumieni są przetwarzane przez usługę zewnętrzną; nie przekazujemy jej ciasteczek logowania ani haseł użytkownika.

Projekt używa także AndroidX Media3, AndroidX Core, Jetpack Compose, Coil, OkHttp i Kotlin Coroutines — każda z tych bibliotek ma własną licencję i wymagane noty.

Przed publiczną dystrybucją aplikacji łączącej komponenty GPL należy przeanalizować i spełnić warunki GPL, w tym obowiązki dotyczące udostępnienia odpowiedniego kodu źródłowego, zachowania informacji o prawach autorskich i dołączenia tekstu licencji.

YT Flow jest nieoficjalnym projektem i nie jest aplikacją YouTube, Flow ani NewPipe.

W wersji 0.9.3 plik `ProgressiveDashManifest.kt` jest adaptacją generatora manifestu z publicznego kodu Flow (GPL-3.0):
- https://github.com/Flow-Tube/Flow/blob/main/app/src/main/java/io/github/aedev/flow/player/resolver/ProgressiveDashManifest.kt
- https://github.com/Flow-Tube/Flow/blob/main/app/src/main/java/io/github/aedev/flow/player/resolver/VideoPlaybackResolver.kt

Zmodyfikowany kod pozostaje objęty warunkami licencji GPL-3.0; do paczki dołączono tekst licencji w pliku `LICENSE`.

W wersji 0.9.5 dodano profil klienta InnerTube `ANDROID_KIDS` (ID 18, wersja 7.36.1), oparty na publicznie opisanych parametrach klienta aplikacji YouTube Kids. Nie skopiowano kodu źródłowego z aplikacji YouTube Kids; implementacja żądania została napisana w YT Flow. Profil klienta oraz zachowanie odpowiedzi zostały opisane m.in. w:
- https://github.com/ReVanced/revanced-integrations/issues/3534
- https://github.com/Benjamin-Loison/YouTube-Internal-Clients

Nie jest to oficjalne API YouTube. YouTube może zmieniać lub blokować te parametry.

## Home feed in 0.9.6

The Start-tab feed layout is an independent Compose implementation informed by the visible interaction pattern of Flow's Home Feed (large video thumbnail, title, channel identity, and metadata). No Flow home-screen source files or FlowNeuro recommendation-engine code were copied for this UI. The feed obtains actual YouTube search results through this project's existing NewPipe Extractor integration and uses its own category query mapping/cache. It is a lightweight discovery feed, not FlowNeuro's personalized recommendation algorithm.


## Native VISIONOS playback fallback in YT Flow 0.9.18

The `VISIONOS` InnerTube client profile and its placement in the direct-stream fallback sequence are based on the public Flow-Tube/Flow implementation (GPL-3.0), particularly `app/src/main/java/io/github/aedev/flow/innertube/models/YouTubeClient.kt` and `app/src/main/java/io/github/aedev/flow/player/stream/ClientLadder.kt` in the upstream repository: https://github.com/Flow-Tube/Flow. The matching media-request User-Agent and the browser-family request headers for `TVHTML5` were also checked against `app/src/main/java/io/github/aedev/flow/player/datasource/GoogleVideoRequestPolicy.kt`. YT Flow's request and response parsing are implemented in its own `TizenFallbackStreamResolver.kt` and `PlaybackService.kt`; this update does not copy the full Flow player, SABR subsystem, or UI. The source remains under GPL-3.0 and this provenance notice is retained with the source distribution.


## Direct ANDROID_VR format attempt in YT Flow 0.9.20

The additional `ANDROID_VR` client profile (client ID/version and User-Agent) was checked against the public Flow-Tube/Flow GPL-3.0 source, particularly `app/src/main/java/io/github/aedev/flow/innertube/models/YouTubeClient.kt`: https://github.com/Flow-Tube/Flow. Its position after VISIONOS and before TV_TIZEN is YT Flow's own fallback policy, not a claim about Flow's full client-ladder order. The request/response handling in YT Flow remains its own implementation. This change does not port Flow's WEB/MWEB PO-token attestation or SABR subsystem.
