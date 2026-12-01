#!/usr/bin/env bash
# Сборка APK без Gradle: aapt2 -> javac -> d8 -> zip -> zipalign -> apksigner.
#
# Пути можно задать явно:
#   ANDROID_JAR=/path/android.jar BUILD_TOOLS=/path/build-tools ./build.sh
# Иначе скрипт ищет их в ../.toolchain (структура описана в README).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
TC="$ROOT/../.toolchain"

find_jdk() {
    if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
        echo "$JAVA_HOME"; return
    fi
    local d
    d="$(ls -d "$TC"/jdk-* 2>/dev/null | head -1)"
    [ -n "$d" ] && { echo "$d"; return; }
    if command -v javac >/dev/null 2>&1; then
        echo "$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")"
    fi
}

find_build_tools() {
    if [ -n "${BUILD_TOOLS:-}" ] && [ -x "$BUILD_TOOLS/aapt2" ]; then
        echo "$BUILD_TOOLS"; return
    fi
    local d
    for d in "$TC"/build-tools/* "$TC"/android-*/ "$TC"/*/; do
        [ -x "$d/aapt2" ] && { echo "${d%/}"; return; }
    done
}

find_android_jar() {
    if [ -n "${ANDROID_JAR:-}" ] && [ -f "$ANDROID_JAR" ]; then
        echo "$ANDROID_JAR"; return
    fi
    local d
    for d in "$TC"/platforms/android-*/ "$TC"/android-platform-*/ "$TC"/android-*/; do
        [ -f "$d/android.jar" ] && { echo "${d%/}/android.jar"; return; }
    done
    local sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
    [ -f "$sdk/platforms/android-33/android.jar" ] && { echo "$sdk/platforms/android-33/android.jar"; return; }
}

JAVA_DIR="$(find_jdk)"
BUILD_TOOLS_DIR="$(find_build_tools)"
ANDROID_JAR_FILE="$(find_android_jar)"

[ -n "$JAVA_DIR" ] || { echo "Нет JDK: задайте JAVA_HOME или положите JDK в $TC" >&2; exit 1; }
[ -n "$BUILD_TOOLS_DIR" ] || { echo "Нет build-tools (aapt2/d8): задайте BUILD_TOOLS" >&2; exit 1; }
[ -n "$ANDROID_JAR_FILE" ] || { echo "Нет android.jar: задайте ANDROID_JAR" >&2; exit 1; }

export JAVA_HOME="$JAVA_DIR"
export PATH="$JAVA_DIR/bin:$PATH"

AAPT2="$BUILD_TOOLS_DIR/aapt2"
D8="$BUILD_TOOLS_DIR/d8"
ZIPALIGN="$BUILD_TOOLS_DIR/zipalign"
APKSIGNER="$BUILD_TOOLS_DIR/apksigner"
KEYTOOL="$JAVA_DIR/bin/keytool"

VERSION_NAME="1.1.0"
VERSION_CODE="2"

BUILD="$ROOT/build"
rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen"

echo "[1/7] aapt2 link"
"$AAPT2" link \
    -o "$BUILD/app-unsigned.apk" \
    -I "$ANDROID_JAR_FILE" \
    --manifest "$ROOT/AndroidManifest.xml" \
    --java "$BUILD/gen" \
    --min-sdk-version 24 \
    --target-sdk-version 29 \
    --version-code "$VERSION_CODE" \
    --version-name "$VERSION_NAME" \
    --auto-add-overlay

echo "[2/7] javac"
find "$ROOT/src" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
"$JAVA_DIR/bin/javac" -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
    -d "$BUILD/classes" \
    -classpath "$ANDROID_JAR_FILE" \
    @"$BUILD/sources.txt"

echo "[3/7] d8"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$D8" --lib "$ANDROID_JAR_FILE" --min-api 24 --output "$BUILD/dex" @"$BUILD/classes.txt"

echo "[4/7] add classes.dex"
cp "$BUILD/app-unsigned.apk" "$BUILD/app-dex.apk"
( cd "$BUILD/dex" && zip -q "$BUILD/app-dex.apk" classes.dex )

echo "[5/7] zipalign"
"$ZIPALIGN" -f 4 "$BUILD/app-dex.apk" "$BUILD/app-aligned.apk"

echo "[6/7] keystore"
KS="$ROOT/debug.keystore"
if [ ! -f "$KS" ]; then
    "$KEYTOOL" -genkeypair -keystore "$KS" -storepass android -keypass android \
        -alias androiddebugkey -dname "CN=Android Debug,O=Android,C=US" \
        -keyalg RSA -keysize 2048 -validity 10000 >/dev/null 2>&1
fi

echo "[7/7] sign"
"$APKSIGNER" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out "$BUILD/phonecam.apk" "$BUILD/app-aligned.apk"

echo
echo "Готово: $BUILD/phonecam.apk"
ls -l "$BUILD/phonecam.apk"
