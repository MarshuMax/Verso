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
    adb get-state >/dev/null 2>&1 || die "no Android device or emulator connected (start one with: emulator -avd pixel_10_api37_google_apis)"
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
