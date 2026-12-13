# YT Flow 0.9.9 – wersja testowa

Nieoficjalny, eksperymentalny odtwarzacz wideo na Androida. To repozytorium zawiera kod źródłowy przetestowanej wersji **0.9.9**. Projekt nie jest powiązany z YouTube, Google, Flow ani NewPipe.

## Funkcje

- Ekran Start z miniaturami, tytułami, nazwami kanałów i informacjami o filmach.
- Odtwarzanie Media3, działanie w tle i mini player w aplikacji.
- Środkowy Play/Pauza oraz przyciski cofania i przewijania o 10 sekund.
- Automatycznie znikające kontrolki, wybór jakości i pełny ekran.
- Awaryjna obsługa materiałów „dla dzieci” przez nieoficjalny klient `ANDROID_KIDS`, a następnie `TV_TIZEN`.
- Diagnostyka odtwarzania w samej aplikacji.

## Przygotowanie projektu do GitHuba – Windows

1. Rozpakuj ZIP do zwykłego folderu na dysku.
2. Kliknij dwukrotnie `PREPARE-PUBLIC-RELEASE.bat`.
3. Skrypt pobierze oficjalny Gradle Wrapper z przypiętego commitu Gradle `2ba2e7612d71111c28a471d1c68e0a7bf8605a7c` i sprawdzi jego SHA-256.
4. Następnie uruchomi oficjalny Wrapper, który pobierze Gradle 9.9.4 i sprawdzi sumę kontrolną dystrybucji.
5. Kontynuuj tylko wtedy, gdy pojawi się komunikat o powodzeniu oraz wersja Gradle 9.9.4.

Jeżeli kontrola SHA-256 się nie powiedzie, nie omijaj jej i nie publikuj projektu. Prześlij komunikat błędu do pomocy.

## Budowanie APK

1. Otwórz folder główny projektu w Android Studio: **File → Open**.
2. Poczekaj na Gradle Sync.
3. Zbuduj APK przez **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
4. Przetestuj nowy APK przed opublikowaniem go jako Release.

Wersja aplikacji pozostaje `0.9.9` (versionCode `29`), identyfikator: `pl.ytflow.app`.

## Publikacja na GitHubie

Po poprawnym przygotowaniu Wrappera i kompilacji:

1. Otwórz swoje publiczne repozytorium `YT-Flow`.
2. Kliknij **Add file → Upload files**.
3. Przeciągnij zawartość folderu projektu (nie sam folder nadrzędny) na stronę.
4. Zatwierdź przez **Commit changes**.
5. W sekcji **Releases** utwórz testowe wydanie `v0.9.9` i dołącz sprawdzony plik APK. APK nie dodawaj do głównego katalogu repozytorium.

W repozytorium nie umieszczaj kluczy podpisujących, haseł, pliku `local.properties`, ani prywatnych konfiguracji.

## Licencja i ograniczenia

Projekt jest udostępniany na licencji GNU GPL v3.0. Informacje o NewPipe Extractor, kodzie Flow i pozostałych zależnościach znajdują się w `LICENSE-NOTES.md` oraz `THIRD_PARTY_NOTICES.md`. Mechanizmy ekstrakcji YouTube są nieoficjalne i mogą przestać działać po zmianach po stronie YouTube.
