# YT Flow 0.9.40

Nieoficjalny, eksperymentalny odtwarzacz wideo na Androida (Kotlin, Jetpack Compose, Media3/ExoPlayer, NewPipeExtractor). To repozytorium zawiera pełny kod źródłowy wersji **0.9.40**. Projekt nie jest powiązany z YouTube, Google, Flow ani NewPipe.

## Funkcje

- Wielowariantowy lokalny manifest DASH (płynne przełączanie jakości do 2160p 4K z priorytetem sprzętowych kodeków `avc1 > vp09 > av01`) oraz Media3 oparte na wspólnym `OkHttpDataSource`.
- Inteligentny wybór ścieżki dźwiękowej (priorytet oryginału nad dubbingiem AI) oraz ręczne przełączanie ścieżek audio w ustawieniach odtwarzacza.
- Prędkość odtwarzania (`0.5x`–`2x`), gesty podwójnego stuknięcia ±10 s, pętla filmu, powiązane filmy („Następne”) z autoodtwarzaniem, przycisk Udostępnij oraz odbieranie linków YouTube z systemu (`ACTION_VIEW` / `ACTION_SEND`).
- Modułowa architektura (`PlayerViewModel` + `StateFlow`), 29 testów jednostkowych JUnit, wariant `release` z R8/ProGuard oraz automatyczne CI w GitHub Actions (`testDebugUnitTest` + `lintDebug`).

- Ekran Start z miniaturami, tytułami, nazwami kanałów i informacjami o filmach.
- Odtwarzanie Media3, działanie w tle, mini-player w aplikacji i systemowy obraz w obrazie (PiP) podczas aktywnego odtwarzania na obsługiwanych urządzeniach.
- Środkowy Play/Pauza oraz przyciski cofania i przewijania o 10 sekund.
- Rotowane źródła filmów na ekranie Start; wyniki są mieszane przy odświeżeniu.
- Wyszukiwanie z przyciskiem „Pokaż więcej wyników” i pobieraniem kolejnych stron.
- Automatycznie znikające kontrolki, wybór jakości i pełny ekran.
- Natywna awaryjna obsługa filmów przez drabinkę InnerTube: `ANDROID_KIDS`, `VISIONOS`, dodatkowy kandydat bezpośrednich formatów `ANDROID_VR`, a następnie `TV_TIZEN`.
- Odtwarzacz awaryjny WebView korzysta z oficjalnego YouTube IFrame Player API; w 0.9.21 poprawiono rozmiar ramki, a w 0.9.22 dodano mini-odtwarzacz zachowujący tę samą instancję WebView po naciśnięciu Wstecz. W 0.9.27 poprawiono ponowny pomiar stabilnego kontenera po zmianie rozmiaru i dodano obsługę pełnego ekranu osadzonego YouTube.
- Zachowanie zgodnego User-Agenta klienta `VISIONOS` również podczas pobierania strumieni Googlevideo przez Media3; analogicznie dla `TV_TIZEN`, wraz z nagłówkami Origin/Referer/Sec-Fetch wymaganymi dla klienta TVHTML5.
- Ujednolicenie identyfikatora `TV_TIZEN` z logiką stanu odtwarzacza, aby prawidłowo rozpoznawać ostatni etap awaryjny.
- Kontrola pierwszej klatki: sam działający dźwięk nie jest uznawany za poprawne uruchomienie obrazu; aplikacja próbuje kolejnego natywnego klienta w tej samej sesji Media3.
- Dodatkowa obsługa pojedynczych strumieni MP4/WebM zawierających jednocześnie obraz i dźwięk.
- Przejście do kolejnego klienta po niekompletnych danych lub odrzuceniu strumienia: Android Kids → VISIONOS → ANDROID_VR → TV_TIZEN.
- Przycisk „Kopiuj diagnostykę odtwarzania” dostępny bezpośrednio pod odtwarzaczem także wtedy, gdy słychać dźwięk, ale brakuje obrazu. W trybie pełnoekranowym dostępny jest przycisk „Raport” po pokazaniu kontrolek.
- Raport zapisuje stan Media3, ścieżki audio/wideo, rozmiar wyjścia dekodera, cykl życia powierzchni oraz zdarzenia WebView/IFrame Player API. Nie zawiera pełnych adresów strumieni ani ciasteczek logowania.
- Kandydat ANDROID_VR nie wykonuje jeszcze poświadczenia DroidGuard. Rozszerzenie drabinki nie jest pełnym przeniesieniem systemu WEB/MWEB PO Token + SABR z aplikacji Flow.

## Przygotowanie projektu do GitHuba – Windows

1. Rozpakuj ZIP do zwykłego folderu na dysku.
2. Kliknij dwukrotnie `PREPARE-PUBLIC-RELEASE.bat`.
3. Skrypt pobierze oficjalny Gradle Wrapper z przypiętego commitu Gradle `2ba2e7612d71111c28a471d1c68e0a7bf8605a7c` i sprawdzi jego SHA-256.
4. Następnie uruchomi oficjalny Wrapper, który pobierze Gradle 9.9.4 i sprawdzi sumę kontrolną dystrybucji.
5. Kontynuuj tylko wtedy, gdy pojawi się komunikat o powodzeniu oraz wersja Gradle 9.9.4.

Jeżeli kontrola SHA-256 się nie powiedzie, nie omijaj jej i nie publikuj projektu. Prześlij komunikat błędu do pomocy.

## Testowanie i budowanie APK

### Zwykłe testy – bez ręcznego podpisywania

1. Otwórz folder główny projektu w Android Studio: **File → Open**.
2. Jednorazowo przygotuj Gradle Wrapper skryptem `PREPARE-PUBLIC-RELEASE.bat`, a następnie poczekaj na Gradle Sync.
3. Wybierz **Build → Select Build Variant** i ustaw wariant `debug` dla modułu `app`.
4. Wybierz telefon lub emulator i naciśnij zielony przycisk **Run ▶**.
5. Android Studio samo zbuduje i zainstaluje aplikację **YT Flow Debug**. Można ją mieć równolegle ze zwykłym YT Flow. Nie trzeba za każdym razem tworzyć APK ani go ręcznie podpisywać.

Wariant debug ma osobny identyfikator `pl.ytflow.app.debug` i nazwę `YT Flow Debug`. Dane aplikacji testowej są oddzielone od zwykłego YT Flow.

### APK Release do publikacji

1. Wybierz wariant `release`.
2. Użyj klucza podpisującego Release, którego używasz dla zwykłej aplikacji `pl.ytflow.app`.
3. Zbuduj APK przez **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Przetestuj APK przed opublikowaniem go jako Release.

Wersja aplikacji: `0.9.29` (versionCode `49`), identyfikator Release: `pl.ytflow.app`.

## Publikacja na GitHubie

Po poprawnym przygotowaniu Wrappera i kompilacji:

1. Otwórz swoje publiczne repozytorium `YT-Flow`.
2. Kliknij **Add file → Upload files**.
3. Przeciągnij zawartość folderu projektu (nie sam folder nadrzędny) na stronę.
4. Zatwierdź przez **Commit changes**.
5. W sekcji **Releases** utwórz testowe wydanie `v0.9.29` i dołącz sprawdzony plik APK. APK nie dodawaj do głównego katalogu repozytorium.

W repozytorium nie umieszczaj kluczy podpisujących, haseł, pliku `local.properties`, ani prywatnych konfiguracji.

## Licencja i ograniczenia

Projekt jest udostępniany na licencji GNU GPL v3.0. Informacje o NewPipe Extractor, kodzie Flow i pozostałych zależnościach znajdują się w `LICENSE-NOTES.md` oraz `THIRD_PARTY_NOTICES.md`. Mechanizmy ekstrakcji YouTube są nieoficjalne i mogą przestać działać po zmianach po stronie YouTube.

## Zmiana w 0.9.29 – zawartość i zamykanie systemowego PiP

- W systemowym PiP Activity pokazuje wyłącznie pełnoekranowy widok obrazu z tej samej sesji Media3, zamiast skalować cały ekran aplikacji z małą kartą odtwarzacza.
- Zamknięcie okienka PiP zatrzymuje odtwarzanie i czyści aktywny element MediaSession. Powrót przez dotknięcie okienka nie zatrzymuje filmu.
- Na Androidzie 15+ zbędne elementy interfejsu są ukrywane już na początku animacji PiP; na starszych wersjach układ przełącza się w callbacku wejścia do PiP.
- Manifest obsługuje też zmianę `screenLayout`, aby Activity nie była niepotrzebnie odtwarzana podczas zmiany trybu okna.
- Weryfikacji wymaga zachowanie PiP na docelowym urządzeniu; kompilacja APK nie została wykonana w środowisku przygotowującym ZIP.

## Zmiana w 0.9.27 – przywrócenie poprzedniego odtwarzacza

- Wersja 0.9.27 wraca do kodu odtwarzacza i obsługi systemowego PiP z wersji 0.9.25.
- Wycofano zmiany z 0.9.26, które przed wejściem do PiP przebudowywały ekran oraz wymuszały rozmiar iframe przez CSS `!important`.
- Przywrócono poprzednie wymiary i sposób skalowania ramki YouTube, w którym obraz Peppy był ponownie widoczny, choć jego proporcje nadal wymagają osobnej poprawki.
- To wydanie ma przywrócić podgląd systemowego okienka PiP znany z 0.9.25. Nie usuwa jeszcze wcześniejszego problemu wąskiego obrazu w PiP ani nie naprawia ostatecznie proporcji filmu Peppa.
- Nie wprowadzono kolejnej przebudowy instancji WebView ani sposobu utrzymywania odtwarzania po naciśnięciu Wstecz.

## Zmiana w 0.9.21 – poprawka rozmiaru YouTube iframe

Raport z 0.9.20 pokazał, że IFrame Player API zgłaszał `PLAYING`, ale wewnętrzny iframe miał `379x0` i `iframeVisible=false`. W kodzie do opcji konstruktora `YT.Player` przekazywano tekstowe wartości `"100%"`. Dokumentacja YouTube określa `width` i `height` tych opcji jako wymiary w pikselach (liczby). W 0.9.21 aplikacja przekazuje wymiary viewportu jako liczby i wywołuje `setSize()` po uruchomieniu oraz po zmianie rozmiaru okna.

Raport zawiera teraz `iframeAttributeSize`, `iframeComputedSize`, `iframeParentSize`, `iframeVisible` oraz zdarzenia `RESIZE` i `RESIZE_ERROR`. Po teście sprawdź, czy `iframeSize` ma dodatnią wysokość (w orientacji pionowej powinno to być zbliżone do wysokości WebView, np. `379x224`), a `iframeVisible=true`.

## Status kompilacji i testów

Nie udało się uruchomić przypiętej dystrybucji Gradle w środowisku przygotowującym paczkę. Nie wykonano więc kompilacji APK ani testu na telefonie.

Źródła zawierają natywną ścieżkę `ANDROID_KIDS → VISIONOS → ANDROID_VR → TV_TIZEN` oraz diagnostykę oficjalnego odtwarzacza YouTube w WebView. W środowisku przygotowującym tę paczkę zabezpieczenie Wrappera zatrzymało uruchomienie niezweryfikowanej dystrybucji Gradle. Nie wykonano więc pełnej kompilacji APK ani testu na telefonie. Przed publikacją należy zbudować APK w Android Studio, otworzyć wskazany film, odczekać 15–20 sekund i wkleić raport z nowymi zdarzeniami WebView.
