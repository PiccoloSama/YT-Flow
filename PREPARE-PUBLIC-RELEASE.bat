@echo off
setlocal
cd /d "%~dp0"
echo YT Flow - instalacja oficjalnego Gradle Wrapper i weryfikacja Gradle 9.9.4
echo.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\Install-VerifiedGradleWrapper.ps1"
if errorlevel 1 goto failed

echo.
echo Sprawdzam oficjalny Gradle Wrapper i pobieram przypieta dystrybucje Gradle 9.9.4...
call "%~dp0gradlew.bat" --version
if errorlevel 1 goto failed

echo.
echo GOTOWE: oficjalny Wrapper zostal zainstalowany, a Gradle 9.9.4 uruchomil sie poprawnie.
echo Nastepnie otworz ten folder w Android Studio, wykonaj Gradle Sync i zbuduj testowy APK.
echo Dopiero po udanym tescie przeslij zawartosc folderu na GitHub.
echo.
pause
exit /b 0

:failed
echo.
echo PRZYGOTOWANIE NIE POWIODLO SIE. Nie publikuj jeszcze tego folderu.
echo Skopiuj tresc tego okna lub zrob zrzut ekranu i przeslij go do ChatGPT.
echo.
pause
exit /b 1
