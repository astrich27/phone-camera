#!/usr/bin/env bash
# Скачивает минимальный Android-toolchain для сборки APK без Gradle.
# Результат кладётся в ../.toolchain (JDK 17, build-tools 34, platform android-29).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
TC="$ROOT/../.toolchain"
mkdir -p "$TC"
cd "$TC"

JDK_URL="https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
BT_URL="https://dl.google.com/android/repository/build-tools_r34-linux.zip"
PLATFORM_URL="https://dl.google.com/android/repository/platform-29_r03.zip"

if ! ls -d jdk-17* >/dev/null 2>&1; then
    echo "[1/3] JDK 17"
    curl -sSL -o jdk17.tar.gz "$JDK_URL"
    tar xzf jdk17.tar.gz
    rm -f jdk17.tar.gz
else
    echo "[1/3] JDK 17 уже есть"
fi

if [ ! -d android-14 ]; then
    echo "[2/3] build-tools 34"
    curl -sSL -o bt.zip "$BT_URL"
    unzip -q bt.zip
    rm -f bt.zip
else
    echo "[2/3] build-tools уже есть"
fi

if [ ! -d android-10 ]; then
    echo "[3/3] platform android-29"
    curl -sSL -o plat.zip "$PLATFORM_URL"
    unzip -q plat.zip
    rm -f plat.zip
else
    echo "[3/3] platform уже есть"
fi

echo "Готово: $TC"
