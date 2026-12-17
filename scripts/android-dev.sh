#!/usr/bin/env bash
# Builds, installs, runs and captures Verso's Android app on a device or emulator.
#
#   scripts/android-dev.sh build          build the debug APK
#   scripts/android-dev.sh install        install the built APK
#   scripts/android-dev.sh run            restart the installed app
#   scripts/android-dev.sh capture [out]  screenshot (default: screenshots/android/<timestamp>.png)
#
# `build` runs Gradle in mobile/, which builds verso-mobile for arm64-v8a and
# x86_64 with cargo-ndk and generates the UniFFI Kotlin bindings.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK="$ROOT/mobile/androidApp/build/outputs/apk/debug/androidApp-debug.apk"
PACKAGE=app.versoreader
ACTIVITY="$PACKAGE/.MainActivity"

usage() {
    sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//'
}

die() {
    echo "$0: $*" >&2
    exit 2
}

need_device() {
    command -v adb >/dev/null 2>&1 || die "adb not found (set ANDROID_HOME or add platform-tools to PATH)"
    if [ -n "${ANDROID_SERIAL:-}" ]; then
        adb -s "$ANDROID_SERIAL" get-state >/dev/null 2>&1 ||
            die "Android device $ANDROID_SERIAL is not connected or ready (check: adb devices)"
        return
    fi
    local devices count
    devices="$(adb devices | awk 'NR > 1 && NF >= 2 && $1 != "*" { print $1 }')"
    count="$(printf '%s\n' "$devices" | sed '/^$/d' | wc -l)"
    if [ "$count" -eq 0 ]; then
        die "no Android device or emulator connected (start one with: emulator -avd pixel_10_api37_google_apis)"
    fi
    if [ "$count" -gt 1 ]; then
        die "more than one Android device is attached; set ANDROID_SERIAL to choose one (check: adb devices)"
    fi
    adb get-state >/dev/null 2>&1 || die "Android device is not ready (unauthorized or offline; check: adb devices)"
}

case "${1:-}" in
    build)
        [ $# -eq 1 ] || { usage >&2; exit 2; }
        exec "$ROOT/mobile/gradlew" -p "$ROOT/mobile" :androidApp:assembleDebug
        ;;
    install)
        [ $# -eq 1 ] || { usage >&2; exit 2; }
        [ -f "$APK" ] || die "no APK at $APK; run scripts/android-dev.sh build first"
        need_device
        adb install -r "$APK"
        ;;
    run)
        [ $# -eq 1 ] || { usage >&2; exit 2; }
        need_device
        adb shell am start -W -S -n "$ACTIVITY"
        ;;
    capture)
        [ $# -le 2 ] || { usage >&2; exit 2; }
        need_device
        from="$PWD"
        arg="${2:-}"
        if [[ "$arg" == /* ]]; then
            out="$arg"
        elif [ -n "$arg" ]; then
            out="$from/$arg"
        else
            out="$ROOT/screenshots/android/$(date +%Y%m%d-%H%M%S).png"
        fi
        mkdir -p "$(dirname "$out")"
        adb exec-out screencap -p > "$out"
        echo "$out"
        ;;
    -h|--help)
        usage
        ;;
    *)
        usage >&2
        exit 2
        ;;
esac
