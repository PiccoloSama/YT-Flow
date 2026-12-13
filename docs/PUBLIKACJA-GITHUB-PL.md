# Publikacja YT Flow 0.9.9 na GitHubie – instrukcja

Ta instrukcja zakłada, że masz już utworzone publiczne repozytorium `YT-Flow` z plikiem README i licencją GPL-3.0.

## 1. Przygotuj folder projektu

1. Rozpakuj pobrany ZIP.
2. Uruchom `PREPARE-PUBLIC-RELEASE.bat` dwukrotnym kliknięciem.
3. Poczekaj na pobranie Wrappera i Gradle. Nie zamykaj okna.
4. Końcowy komunikat musi potwierdzić Gradle 9.9.4. Jeśli skrypt pokaże błąd sumy kontrolnej, nie kontynuuj.

## 2. Sprawdź projekt

1. Uruchom Android Studio.
2. Wybierz **File → Open** i wskaż folder zawierający `settings.gradle.kts`.
3. Poczekaj na **Gradle Sync**.
4. Wybierz **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. Zainstaluj i sprawdź APK. Nie publikuj go, dopóki sam nie potwierdzisz, że działa.

## 3. Wgraj kod źródłowy

1. Zaloguj się do GitHuba.
2. Otwórz swoje repozytorium `YT-Flow`.
3. Kliknij **Add file → Upload files**.
4. Otwórz w Eksploratorze plików folder `YTFlow-v0.9.9-GitHub-Source`.
5. Zaznacz całą jego zawartość (Ctrl+A) i przeciągnij ją na stronę GitHuba. Przeciągaj zawartość, nie sam folder nadrzędny.
6. Jeśli GitHub zgłosi konflikt dla początkowych plików `README.md` albo `LICENSE`, nie kasuj przypadkowo pozostałych plików. Zatrzymaj się i prześlij zrzut ekranu — pomożemy podmienić te dwa pliki bez utraty reszty.
7. W polu wiadomości commit wpisz `Publish YT Flow 0.9.9 source` i kliknij **Commit changes**.
8. Otwórz zakładkę **Actions** i sprawdź, czy `Gradle Wrapper validation` zakończyła się powodzeniem.

## 4. Opublikuj APK do pobrania

1. Na stronie repozytorium znajdź **Releases**.
2. Kliknij **Draft a new release**.
3. Tag: `v0.9.9`.
4. Tytuł: `YT Flow 0.9.9 – Test build`.
5. Opis: `Test build. Please report bugs and include Android version and device model.`
6. Zaznacz **Set as a pre-release**.
7. Przeciągnij przetestowany plik APK z `app/build/outputs/apk/debug/` do sekcji załączników.
8. Obok APK możesz dodać wygenerowany plik tekstowy z jego sumą SHA-256.
9. Kliknij **Publish release**.

Znajomi będą mogli pobrać aplikację bez zakładania konta GitHub, korzystając z linku do sekcji Releases.

## 5. Czego nie wysyłać na GitHub

Nie dodawaj `local.properties`, plików klucza podpisującego (`.jks`, `.keystore`, `.p12`), haseł ani prywatnych plików konfiguracyjnych. APK dodaj do Release, nie do głównej zawartości repozytorium.
