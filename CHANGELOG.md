## 0.9.40 (60) – gotowość produkcyjna release (R8/ProGuard), CI i higiena kodu

- Dodano konfigurację wariantu `release` z optymalizacją R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) oraz dedykowany plik `app/proguard-rules.pro` (zachowanie czytelnych stack trace'ów, reguły dla NewPipeExtractor/Rhino, Media3, OkHttp i bezparametrowego konstruktora `PlayerViewModel`).
- Dodano workflow GitHub Actions `.github/workflows/android-ci.yml`, który przy każdym pushu i Pull Requeście uruchamia testy jednostkowe (`testDebugUnitTest`) oraz Android Lint (`lintDebug`).
- Wyeliminowano ostatnie 4 operatory `!!` w `ProgressiveDashManifest.kt` (0× `!!` w całym kodzie produkcyjnym) oraz dodano jawne przepuszczanie `CancellationException` w korutynach ekranów `HomeScreen`, `SearchScreen` i warstwie ekstrakcji.
- Wyłączono automatyczny chmurowy backup danych aplikacji (`android:allowBackup="false"`), aby lokalna historia i ulubione nie trafiały automatycznie do kopii zapasowej systemu.
- Dodano testy jednostkowe `CoroutineUtilsTest` (łącznie 29 testów JUnit) oraz zaktualizowano dokumentację wydawniczą.

## 0.9.39 (59) – gesty ±10 s, powiązane filmy („Następne”), pętla i autoodtwarzanie

- Dodano gest podwójnego stuknięcia w lewą/prawą stronę wideo (±10 s z kumulacją szybkich stuknięć i wizualnym wskaźnikiem) oraz podwójne stuknięcie w środek obrazu do przełączania Play/Pauza.
- Dodano sekcję powiązanych filmów **Następne** pod opisem filmu (na podstawie `StreamInfo.getRelatedItems()`, z deduplikacją w `YouTubeRelatedVideosFilter` i przełączaniem jednym dotknięciem).
- Dodano przełączniki **Pętla filmu** (`REPEAT_MODE_ONE` ze znacznikiem na pasku) i **Autoodtwarzanie następnego** z ochroną przed zapętleniem ostatnio odtwarzanych filmów oraz 3 nowe testy JUnit (27 testów).

## 0.9.38 (58) – poprawka synchronizacji ręcznego wyboru jakości 4K w PlayerViewModel

- Poprawiono kolejność zapisu flagi ręcznego wyboru jakości przed wywołaniem `setTrackSelectionParameters` oraz odczyt bieżącego `viewModel.uiState.value` w callbackach `Player.Listener`.
- Rozszerzono zabezpieczenie przed ucieczką do WebView również na zacięcie buforowania (`BUFFERING_STALL`) i przywrócone sesje odtwarzania, wraz z testami regresyjnymi w `PlayerViewModelTest`.

## 0.9.37 (57) – refaktor odtwarzacza na PlayerViewModel i StateFlow

- Wydzielono stan i logikę odtwarzacza z `PlayerScreen.kt` do `PlayerViewModel`, `PlayerUiState`, `PlayerCommentsSection` i `CoroutineUtils` (bez dodawania ciężkiego DI).
- Zredukowano rozmiar `PlayerScreen.kt` o połowę, usunięto wszystkie operatory `!!` w warstwie UI i dodano 6 testów jednostkowych maszyny stanów w `PlayerViewModelTest`.

## 0.9.36 (56) – wielowariantowy lokalny DASH 4K, OkHttpDataSource i proporcje 16:9

- Rozszerzono `ProgressiveDashManifest` o budowanie jednego wielowariantowego manifestu DASH MPD (360p–4K, priorytet kodeków `avc1 > vp09 > av01` oraz wiele ścieżek audio z rolami `main`/`dub`) dla NewPipe i fallbacku InnerTube.
- Przełączono Media3 w `PlaybackService` na `OkHttpDataSource` współdzielący pulę połączeń `SharedHttpClient.mediaClient` (HTTP/2, `callTimeout = 0`).
- Zabezpieczono ręczną zmianę jakości przed eskalacją do `YouTubeEmbedFallback`, ujednolicono menu jakości i zamieniono sztywną wysokość okna wideo na proporcje `16:9`.

## 0.9.35 (55) – wybór ścieżki dźwiękowej, prędkość odtwarzania i obsługa linków YouTube

- Dodano `YouTubeAudioTrackSelector` (priorytet oryginalnej ścieżki audio nad automatycznym dubbingiem AI) oraz ręczne przełączanie ścieżki dźwiękowej w oknie ustawień odtwarzacza.
- Dodano wybór prędkości odtwarzania (`0.5x`–`2x`) ze znacznikiem na dolnym pasku, obsługę linków systemowych (`ACTION_VIEW` i `ACTION_SEND`) oraz przycisk **Udostępnij** na ekranie odtwarzacza.

## 0.9.34 (54) – uproszczenie TizenFallbackStreamResolver, YouTubeUrlParser i testy JUnit

- Wydzielono czysty parser URL (`YouTubeUrlParser`), etykiety jakości (`YouTubeQualityLabel`) i uproszczono obsługę drabinki klientów w `TizenFallbackStreamResolver` (usunięcie blokującego `Thread.sleep` na rzecz `delay`).
- Dodano pierwsze 10 testów jednostkowych JUnit dla parsera URL, etykiet jakości i generowania manifestów DASH.

## 0.9.33 (53) – modularyzacja MainActivity na pakiety UI

- Rozbito monolityczny `MainActivity.kt` (~3 900 linii) na 13 wyspecjalizowanych plików w pakietach `ui/home`, `ui/search`, `ui/library`, `ui/settings`, `ui/player`, `ui/components` i `ui/theme`.

## 0.9.32 (52) – SharedHttpClient, równoległy Start, LazyColumn i wektorowe ikony

- Wprowadzono wspólną pulę `SharedHttpClient`, równoległe pobieranie kategorii ekranu Start (`async`/`awaitAll`), asynchroniczny zapis biblioteki w tle (`YTFlowLibraryIO`), zachowanie stanu wyszukiwania między zakładkami, migrację list na `LazyColumn` oraz wektorowe ikony `YtFlowIcons`.

## 0.9.31 (51) – Audio Focus, bezpieczny rejestr strumieni i zserializowana maszyna błędów

- Dodano obsługę Audio Focus i pauzowanie po odłączeniu słuchawek (`setHandleAudioBecomingNoisy`), rejestr `PlaybackStreamRegistry` (tokeny w RAM zamiast surowych URL-i w IPC), blokadę obcych komend w `MediaSession.Callback` oraz zserializowaną obsługę błędów odtwarzacza.

## 0.9.30
- Naprawa zamykania systemowego okna PiP: po zamknięciu Androida aplikacja odczekuje na rozróżnienie zamknięcia od rozwinięcia okna; jeśli Activity nie odzyska fokusu, zatrzymuje i czyści odtwarzanie Media3.

## 0.9.29 (49) – pełnoekranowa zawartość PiP i zatrzymywanie po zamknięciu

- Podczas przejścia do systemowego PiP aplikacja przełącza zawartość Activity na osobny, pełnoekranowy `PlayerView`, podłączony do tej samej sesji Media3. W PiP nie jest już zmniejszany cały ekran aplikacji z małą kartą odtwarzacza.
- `PlayerView` w PiP używa `RESIZE_MODE_FIT`, więc dopasowuje obraz do faktycznych proporcji dekodowanego filmu bez przycinania go do fragmentu okna.
- Na Androidzie 15+ układ wideo jest przełączany już przy rozpoczęciu animacji PiP; na starszych wersjach następuje to w standardowym callbacku wejścia do PiP. Po powrocie do aplikacji normalny interfejs jest przywracany.
- Zamknięcie systemowego okienka PiP (zamiast powrotu do aplikacji) zatrzymuje odtwarzacz i czyści element multimedialny w usłudze MediaSession, aby dźwięk nie grał dalej w tle.
- Nie zmieniano ekstrakcji strumieni ani WebView/IFrame Player API. Zmiany dotyczą tylko systemowego PiP dla natywnego odtwarzacza Media3.
- Pełna kompilacja Gradle i testy na urządzeniu nadal wymagają sprawdzenia w Android Studio.

## 0.9.29 (49)

- During system PiP, render a dedicated full-window Media3 PlayerView connected to the existing service-owned MediaController, instead of shrinking the app's normal Scaffold and its small in-app player card.
- Configure the PiP PlayerView with FIT resizing so the full decoded video frame is visible without cropping.
- On Android 15+, switch to the video-only presentation as the PiP transition begins; on earlier versions, switch in the standard PiP-enter callback. Restore the normal app UI when returning from PiP.
- When the system PiP window is dismissed rather than expanded back into the app, stop playback and clear the service-owned media item so audio does not continue in the background.
- No stream extraction or WebView/IFrame behavior was changed. Full Android Gradle build and on-device verification remain required.

## 0.9.28 (48) – rzeczywiste proporcje obrazu w systemowym PiP

- Zastąpiono stałe 16:9 w parametrach Android PiP proporcjami rzeczywiście dekodowanego materiału Media3.
- Uwzględniono szerokość i wysokość klatki, pixelWidthHeightRatio oraz obrót 90°/270°.
- Proporcje są aktualizowane po zdarzeniu `onVideoSizeChanged`, więc kolejny film nie powinien dziedziczyć kształtu poprzedniego.
- Ograniczono wynik do zakresu obsługiwanego przez Android PiP (1:2.39–2.39:1); nie zmieniano rozmiaru ani CSS WebView i nie modyfikowano ścieżki wejścia do PiP.
- Pełna kompilacja Gradle i test na urządzeniu nadal wymagają sprawdzenia w Android Studio.

## 0.9.27 (47) – przywrócenie poprzedniej ścieżki PiP i WebView

- Przywrócono kod odtwarzacza i obsługę systemowego PiP z 0.9.25.
- Wycofano eksperymentalną zmianę układu przed wejściem do PiP z 0.9.26, po której użytkownik zgłosił zniknięcie podglądu okienka.
- Wycofano wymuszanie wymiarów iframe przez CSS `!important` i pozostałe zmiany rozmiarowania z 0.9.26, po których zniknął obraz filmu Peppa.
- Zachowano poprawkę pełnego ekranu YouTube wprowadzoną w 0.9.25.
- Jest to wersja przywracająca wcześniejsze zachowanie, a nie ostateczna naprawa proporcji Peppy ani wąskiego obrazu w PiP.
- Pełna kompilacja Gradle i testy na urządzeniu nie zostały wykonane w środowisku przygotowującym paczkę.

# Changelog

## 0.9.28 (48)

- Replaced the hard-coded 16:9 Android Picture-in-Picture aspect ratio with the actual Media3 decoded video display ratio.
- The PiP ratio accounts for encoded width/height, pixel width-height ratio, and 90/270-degree unapplied rotation.
- PiP parameters are refreshed when Media3 reports `onVideoSizeChanged`, avoiding a previous video's fixed ratio being reused for subsequent videos.
- Kept the restored PiP entry path and WebView sizing untouched; no iframe CSS or WebView geometry changes were made.
- Full Android Gradle build and on-device verification remain required.

## 0.9.25 (45)

- Reworked the YouTube embed resize path: the IFrame Player API now measures the live `#player` box in CSS pixels after the WebView/Compose layout has settled, instead of trusting dimensions sent during an intermediate Android layout frame.
- Re-applies iframe sizing after two animation frames and after delayed layout/orientation updates, preventing the old mini-player dimensions from sticking when the player is expanded.
- Added Android WebView custom-view handling for the embedded YouTube fullscreen button, including landscape orientation, system-bar handling, and Back-to-exit behavior.
- Kept the YouTube video frame responsive to its native content ratio; no forced stretch/crop is applied to individual videos.
- Slightly enlarged the in-app embedded mini-player while retaining its 16:9 viewport.
- The complete Android Gradle build and on-device playback/fullscreen behavior still need to be verified in Android Studio.

## 0.9.23 (43)

- Fixed the Debug/Release Kotlin compilation error in the YouTube WebView resize listener: Android's `addOnLayoutChangeListener` supplies a generic `View`, so the callback now safely narrows it to `WebView` before calling `evaluateJavascript()`.
- Added attachment and non-zero-size checks before sending the iframe resize request, preventing delayed layout callbacks from targeting a detached or zero-sized view.
- Preserved the same WebView instance and mini-player behavior introduced in 0.9.22.
- Full Android build and device behavior still need to be verified in Android Studio.

## 0.9.22 (42)

- Fixed the YouTube WebView fallback being destroyed when the user pressed Back: fallback playback now collapses into an in-app mini-player while the same `PlayerScreen`, `WebView`, and YouTube IFrame player remain composed.
- The fallback mini-player stays visible above the app tabs and offers play/pause, expand, and close controls. Closing the mini-player explicitly disposes the WebView; expanding it restores the full player without reloading the iframe.
- The Back action from a WebView fallback now minimizes it instead of clearing the selected video. Native Media3 playback keeps its existing mini-player path.
- Added WebView layout-change resizing so the same YouTube iframe is resized when moving between full player and mini-player dimensions.
- This is an in-app mini-player; it does not claim background audio/PiP support for the WebView fallback. Full APK compilation and device testing remain required.

## 0.9.21 (41)

- Fixed the YouTube IFrame Player API sizing bug: the API constructor now receives numeric pixel dimensions instead of unsupported CSS percentage strings for `width` and `height`.
- The embedded player explicitly sizes its iframe to the WebView viewport and calls `setSize()` after readiness and on viewport/orientation changes.
- Added iframe diagnostics for the actual bounding box, HTML width/height attributes, computed CSS dimensions, visibility, and parent dimensions; added `RESIZE`/`RESIZE_ERROR` events.
- This targets the confirmed 0px iframe height found in the 0.9.20 report (`iframeSize=379x0`, `iframeVisible=false`) while leaving the native stream extraction ladder unchanged.
- No complete APK build or physical-device playback test was performed in this environment.

## 0.9.19 (39)

- Added an always-available “Kopiuj diagnostykę odtwarzania” button below the player, including when audio plays but no video error is raised.
- Added a compact “Raport” action to the fullscreen player controls.
- Manual reports now capture the current Media3 state, playback position, video output size, available surface command, selected/unsupported audio and video tracks, stream selection, and current fallback/error state.
- Added PlayerView surface lifecycle diagnostics for SurfaceView/TextureView creation, availability, size, and destruction.
- Reports continue to exclude signed stream URLs, cookies, and request headers.

## 0.9.18 (38)

- Fixed InnerTube adaptive streams being incorrectly marked as non-adaptive.
- When audio plays without a rendered video frame, try up to two alternate video renditions from the same client before moving to the next client.
- Added safe playback diagnostics for Media3 track support, selected audio/video tracks, and actual video output size.
- Added a one-tap copy of the playback error report, available only when playback has failed. The report excludes signed stream URLs and cookies.

# YT Flow – historia zmian

## 0.9.19 (39) – raport diagnostyczny dostępny podczas odtwarzania
- Dodano widoczny pod odtwarzaczem przycisk „Kopiuj diagnostykę odtwarzania”, także wtedy, gdy dźwięk działa, a obraz pozostaje czarny bez zgłoszenia błędu.
- Dodano przycisk „Raport” do widocznych kontrolek odtwarzacza pełnoekranowego.
- Raport zapisuje bieżący stan Media3, pozycję i czas filmu, rozmiar wyjścia video, dostępność polecenia powierzchni obrazu, wykryte/obsługiwane/wybrane ścieżki audio i video oraz wybrany strumień i stan awaryjnych prób.
- Dodano diagnostykę cyklu życia powierzchni PlayerView (SurfaceView/TextureView, utworzenie, dostępność, rozmiar, zniszczenie).
- Raport nadal pomija podpisane adresy strumieni, ciasteczka i nagłówki żądań.

## 0.9.18 (38) – poprawki wyboru strumienia i diagnostyka obrazu
- Poprawiono oznaczanie rozdzielonych ścieżek audio/wideo jako adaptacyjnych.
- Gdy gra dźwięk, ale nie pojawia się pierwsza klatka, aplikacja sprawdza do dwóch innych wariantów obrazu z tego samego klienta przed przejściem do następnego klienta YouTube.
- Dodano szczegółowe informacje o ścieżkach wideo/audio wykrytych przez Media3 i o rozmiarze obrazu zwróconym przez dekoder.
- Przycisk kopiowania raportu pojawia się wyłącznie po błędzie odtwarzania; raport nie zawiera podpisanych adresów strumieni ani ciasteczek logowania.


## 0.9.17 (37) – natywna drabinka InnerTube i kontrola pierwszej klatki
- Dodano klienta InnerTube `VISIONOS` pomiędzy `ANDROID_KIDS` i `TV_TIZEN`, zgodnie z publicznym profilem klienta w projekcie Flow-Tube/Flow.
- Zachowano właściwy User-Agent klienta VISIONOS również dla żądań mediów Googlevideo wykonywanych przez Media3; tę samą zasadę zastosowano do TV_TIZEN.
- Ujednolicono identyfikator źródła TV_TIZEN z nazwą rozpoznawaną przez stan odtwarzacza, aby kontrola pierwszej klatki i kolejne próby nie traktowały go błędnie jak NewPipe.
- Strumienie VISIONOS są przekazywane do istniejącej usługi Media3, a nie osobnego WebView; gdy natywny strumień jest dostępny, mini-odtwarzacz, PiP i odtwarzanie w tle mogą korzystać z tej samej sesji.
- Dodano kontrolę renderowania pierwszej klatki: dźwięk bez obrazu uruchamia kolejną natywną próbę zamiast pozorować udane odtworzenie.
- Podniesiono wersję do 0.9.17 (versionCode 37).
- Nie wykonano pełnej kompilacji APK ani testu na urządzeniu w środowisku przygotowującym paczkę.

## 0.9.16 (36) – WebView video surface rendering

- Explicitly enable hardware acceleration on the application and main activity.
- Force the YouTube fallback WebView onto a hardware-accelerated view layer.
- Remove Compose rounded-corner clipping from the WebView video container because Chromium may render HTML5 video through a separate hardware surface.
- Preserve the existing direct `/embed/` URL and explicit Referer handling.
- Requires on-device testing; no claim of verified playback is made.

## 0.9.15 (35) – Rework YouTube WebView fallback
- Replaced the nested iframe document loaded with `loadDataWithBaseURL` by a direct load of the official `/embed/VIDEO_ID` endpoint.
- Set the required app-identifying `Referer` explicitly through `WebView.loadUrl(url, additionalHttpHeaders)`, following Google's Android WebView guidance.
- Enabled third-party cookies for this WebView and added a `WebChromeClient` to capture player console errors.
- Added WebView network/HTTP error logging and a visible fallback action instead of leaving users with an unexplained black player surface.

## 0.9.14 (34) – Fix YouTube embedded-player identity in Android WebView
- Fixed the fallback YouTube iframe's WebView base URL: it now uses the installed Android application ID (`https://pl.ytflow.app/`) instead of `https://www.youtube.com/`.
- This supplies the app identity through the HTTP Referer for the embedded player, as required by YouTube's current Android WebView integration guidance, addressing Error 153 / player configuration failures.
- Kept the iframe's `strict-origin-when-cross-origin` referrer policy.

## 0.9.13 (33) – Reliable fallback to TV_TIZEN for Kids playback
- Fixed fallback sequencing for Made-for-Kids videos: when Android Kids returns incomplete/unusable format data, retry directly through TV_TIZEN.
- If Media3 rejects every Android Kids stream, attempt a TV_TIZEN-only playback route before the embedded YouTube fallback.


## 0.9.12 (32) – Last-resort playback for undecoded stream URLs

- InnerTube fallback no longer discards every format solely because the external player-transform service could not decode YouTube's `n` parameter.
- Decoded URLs remain preferred; original URLs are retained as last-resort candidates because an untransformed `n` commonly throttles delivery rather than making a stream unusable.
- Added playback diagnostics when one or more formats need this last-resort path.

## 0.9.11 (31) – More reliable playback for Kids videos

- The ANDROID_KIDS fallback now reads both YouTube `formats` (muxed progressive MP4/WebM) and `adaptiveFormats` (separate video/audio tracks).
- Videos that expose only a single ready-to-play progressive stream are no longer rejected for lacking separate adaptive audio.
- The player prefers the direct muxed stream for ANDROID_KIDS when available, while retaining adaptive qualities as alternatives.
- Media3 requests for ANDROID_KIDS streams use the matching YouTube Kids client User-Agent.

## 0.9.10 (30) – Discovery, PiP and cleanup

- Start feed now rotates among a larger pool of discovery searches and shuffles unique results after cache refresh/expiry.
- Added Android Picture-in-Picture entry while a video is actively playing; requires Android 8.0 or newer and device support.
- App version shown in the header and Settings is read from the installed package metadata.
- Removed the playback-diagnostics panel from Settings.
- Replaced the fixed camera-related search placeholder with a neutral prompt.
- Added a “Pokaż więcej wyników” action using NewPipe continuation pages; additional pages append without duplicating already displayed video URLs.

## GitHub source package correction

- Fixed the Windows PowerShell 5.1 installer encoding: the script is ASCII-only and saved with a UTF-8 BOM. This prevents parser errors on systems that do not default to UTF-8.

## 0.9.10 pre-release (29) – Center playback controls
- Added large centered Play/Pause control over the video surface.
- Added left and right on-video controls for exact 10-second backward/forward jumps.
- Controls auto-hide after four seconds of inactivity while playback is running and reappear on a video tap or control interaction.
- Kept the lower-left Play/Pause and volume controls, quality settings, fullscreen action, home feed, mini-player, diagnostics, background playback and Kids fallback.

## Public-source preparation (no app behavior change)
- Prepared an official Gradle Wrapper installation flow pinned to the Gradle 9.9.4 release.
- Added the official Gradle distribution SHA-256 and Wrapper JAR SHA-256 verification.
- Expanded secret/build-artifact exclusions, security notes, third-party notices and GitHub publication instructions.
- App version at that point was 0.9.10 (versionCode 29).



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


## 0.9.20 (40)

- Added YouTube IFrame Player API diagnostics inside the WebView fallback: API ready, player ready, state changes, error codes, quality/rate, loaded fraction, current time and duration.
- Added WebView page/resource/HTTP errors, renderer-process termination and view geometry/visibility diagnostics. Report output stores only sanitized host/status and player metadata; it never stores full embed/media URLs or cookies.
- Added an ANDROID_VR direct-format InnerTube candidate between VISIONOS and TV_TIZEN, using the public client ID/version/User-Agent profile and loop-safe fallback escalation. The request does not yet provide DroidGuard attestation, so it remains a diagnostic/playability candidate rather than an equivalent port of Flow's attested client path.
- Kept the existing WebView fallback and Media3 player service; no GitHub commits or releases were made.
- This release does not yet include Flow's full WEB/MWEB PO-token attestation and SABR streaming subsystem; it adds a measurable IFrame API fallback and another direct-client rung without pretending the much larger SABR integration is complete.

## 0.9.23 (43) – poprawka kompilacji mini-odtwarzacza YouTube
- Naprawiono błąd kompilacji Kotlin w nasłuchiwaczu zmiany rozmiaru WebView: callback Androida udostępnia `View`, dlatego przed `evaluateJavascript()` referencja jest bezpiecznie zawężana do `WebView`.
- Dodano kontrolę podłączenia widoku i jego wymiarów przed wysłaniem żądania zmiany rozmiaru iframe.
- Zachowano mini-odtwarzacz i wspólną instancję WebView z wersji 0.9.22.
