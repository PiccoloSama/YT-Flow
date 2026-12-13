#!/usr/bin/env sh
# Install Gradle's official Wrapper files and verify the Wrapper JAR SHA-256.
set -eu

GRADLE_COMMIT='2ba2e7612d71111c28a471d1c68e0a7bf8605a7c'
EXPECTED_WRAPPER_JAR_SHA256='621008afc4f5d59357fcf06ffa644dd5aade5e091bdc363742710445f73cdaf8'
EXPECTED_DISTRIBUTION_SHA256='b2e9488498a2495d12f499d55c9a16fc48b1961ef051d384e13276e333de9f9b'
RAW_BASE="https://raw.githubusercontent.com/gradle/gradle/${GRADLE_COMMIT}"

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
PROJECT_ROOT=$(CDPATH= cd -- "$SCRIPT_DIR/.." && pwd)
WRAPPER_DIR="$PROJECT_ROOT/gradle/wrapper"
PROPERTIES_FILE="$WRAPPER_DIR/gradle-wrapper.properties"

[ -f "$PROPERTIES_FILE" ] || { echo "Missing $PROPERTIES_FILE" >&2; exit 1; }
grep -F "$EXPECTED_DISTRIBUTION_SHA256" "$PROPERTIES_FILE" >/dev/null || {
  echo 'Gradle distribution checksum in gradle-wrapper.properties does not match the pinned value.' >&2
  exit 1
}
grep -F 'gradle-9.9.4-bin.zip' "$PROPERTIES_FILE" >/dev/null || {
  echo 'This script is pinned to Gradle 9.9.4.' >&2
  exit 1
}

command -v curl >/dev/null 2>&1 || { echo 'curl is required.' >&2; exit 1; }
if command -v sha256sum >/dev/null 2>&1; then
  sha256_file() { sha256sum "$1" | awk '{print tolower($1)}'; }
elif command -v shasum >/dev/null 2>&1; then
  sha256_file() { shasum -a 256 "$1" | awk '{print tolower($1)}'; }
else
  echo 'sha256sum or shasum is required.' >&2
  exit 1
fi

TMP_DIR=$(mktemp -d "${TMPDIR:-/tmp}/ytflow-wrapper.XXXXXX")
trap 'rm -rf "$TMP_DIR"' EXIT HUP INT TERM

curl -fsSL "$RAW_BASE/gradle/wrapper/gradle-wrapper.jar" -o "$TMP_DIR/gradle-wrapper.jar"
ACTUAL_SHA256=$(sha256_file "$TMP_DIR/gradle-wrapper.jar")
[ "$ACTUAL_SHA256" = "$EXPECTED_WRAPPER_JAR_SHA256" ] || {
  echo "Wrapper JAR SHA-256 mismatch; expected $EXPECTED_WRAPPER_JAR_SHA256, got $ACTUAL_SHA256. Nothing installed." >&2
  exit 1
}

curl -fsSL "$RAW_BASE/gradlew" -o "$TMP_DIR/gradlew"
curl -fsSL "$RAW_BASE/gradlew.bat" -o "$TMP_DIR/gradlew.bat"
grep -F 'gradle-wrapper.jar' "$TMP_DIR/gradlew" >/dev/null
grep -F 'org.gradle.wrapper.GradleWrapperMain' "$TMP_DIR/gradlew" >/dev/null
grep -F 'gradle-wrapper.jar' "$TMP_DIR/gradlew.bat" >/dev/null
grep -F 'org.gradle.wrapper.GradleWrapperMain' "$TMP_DIR/gradlew.bat" >/dev/null

mv "$TMP_DIR/gradle-wrapper.jar" "$WRAPPER_DIR/gradle-wrapper.jar"
cp "$TMP_DIR/gradlew" "$PROJECT_ROOT/gradlew"
cp "$TMP_DIR/gradlew.bat" "$PROJECT_ROOT/gradlew.bat"
chmod +x "$PROJECT_ROOT/gradlew"

FINAL_SHA256=$(sha256_file "$WRAPPER_DIR/gradle-wrapper.jar")
[ "$FINAL_SHA256" = "$EXPECTED_WRAPPER_JAR_SHA256" ] || {
  echo 'Final Wrapper JAR verification failed.' >&2
  exit 1
}
rm -f "$WRAPPER_DIR/GradleWrapperMain.java"

echo 'Official Gradle Wrapper installed and SHA-256 verified.'
echo "Wrapper JAR SHA-256: $FINAL_SHA256"
echo 'Next: run ./gradlew --version to download and verify Gradle 9.9.4.'
