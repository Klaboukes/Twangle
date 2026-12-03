#!/usr/bin/env bash
# Puts a release-type build of the watch app on the watch, for the owner to play on. The watch's UI tests
# install the debug build, whose code runs far too slowly on the watch: its tuner took about 70 ms a frame
# against the release build's 0.3 ms (2026-12-02), so the needle came late and jumped (docs/devices.md,
# *Galaxy Watch 5*). The full check runs this after the watch's tests, so the watch is never left with the
# debug build (owner, 2026-12-03).
#
# The build is :wear's release build (R8, as on Play) signed with this PC's debug key, the key the UI
# tests' debug build has too, so it goes over the debug build in place and Twangle's watch settings stay.
# Twangle signed otherwise (Play's version, or the other PC's) is uninstalled first, which loses them.
#
#   scripts/install-watch-release.sh               build it, then install it
#   scripts/install-watch-release.sh --build-only  only build it (the full check, before the devices)
#   scripts/install-watch-release.sh --built       only install what --build-only made
#
# The device: ANDROID_SERIAL, else the first watch connected (scripts/devices.sh). The install holds the
# watch's lock, so it never swaps the app under another run's tests.
# Exit codes: 0 installed and started (or built), 1 the build or the install failed or the app didn't start
# (the message says why: a hung copy needs a restart of the watch), 3 no watch, 5 another run is
# using the watch (wait for it and run again).
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}"
. "$ROOT/scripts/devices.sh"
PKG=io.github.klaboukes.twangle
LOG=build/install-watch-release.log
APK_DIR=wear/build/outputs/apk/release

build=1 install=1
case "${1:-}" in
    --build-only) install=0 ;;
    --built) build=0 ;;
    "") ;;
    *) sed -n '12,14p' "$0" >&2; exit 2 ;;
esac
mkdir -p build

if [ $build = 1 ]; then
    echo "Building the watch app's release-type build (R8, this PC's debug key)..."
    # The key given for this one call only (no build file changed); the release build's own key stays Play's.
    key="$HOME/.android/debug.keystore"
    if ! ./gradlew :wear:assembleRelease --console=plain -q \
        -Pandroid.injected.signing.store.file="$key" -Pandroid.injected.signing.store.password=android \
        -Pandroid.injected.signing.key.alias=androiddebugkey -Pandroid.injected.signing.key.password=android \
        > "$LOG" 2>&1; then
        echo "FAILED: the build failed (log: $LOG)"
        grep -E "What went wrong|^e: |error:" -A3 "$LOG" | head -12
        exit 1
    fi
fi
[ $install = 1 ] || exit 0

apk="$(find "$APK_DIR" -name '*.apk' -print -quit 2>/dev/null)"
[ -n "$apk" ] || { echo "FAILED: no watch APK in $APK_DIR (build it first)"; exit 1; }

use_device watch
take_phone_lock

if ! out="$(timeout 300 "$ADB_EXE" install -r -g "$apk" 2>&1)"; then
    if ! grep -q INSTALL_FAILED_UPDATE_INCOMPATIBLE <<< "$out"; then
        echo "FAILED: it didn't install: $(tr -d '\r' <<< "$out" | grep -E 'Failure|INSTALL_|error' | head -1)"
        exit 1
    fi
    echo "Twangle on the watch is signed otherwise (Play's, or the other PC's): uninstalling it first (its watch settings go)"
    adb uninstall $PKG > /dev/null 2>&1
    out="$(timeout 300 "$ADB_EXE" install -g "$apk" 2>&1)" || {
        echo "FAILED: it didn't install: $(tr -d '\r' <<< "$out" | grep -E 'Failure|INSTALL_|error' | head -1)"
        exit 1
    }
fi
dismiss_play_protect $PKG

# Starts the app and makes sure its screen comes up. On 2026-12-03 a copy of Twangle left hanging by the watch's
# UI tests "refused to die" (the system's words) through the install, and the watch cancelled every start after
# it (the splash, then the app list) while the install had said it was done. Android gives up on such a copy
# after about 10 s, so a second try usually starts; a copy that hangs on is gone only with a restart of the watch.
# Back on the watch face afterwards, so the app holds no microphone once this is done.
started=0
for try in 1 2; do
    adb shell am force-stop $PKG < /dev/null > /dev/null 2>&1
    adb logcat -c < /dev/null > /dev/null 2>&1
    out="$(timeout 60 "$ADB_EXE" shell am start -W -n $PKG/.wear.WatchActivity < /dev/null 2>&1 | tr -d '\r')"
    if grep -q "^Status: ok" <<< "$out" && grep -q "^TotalTime:" <<< "$out" \
        && ! adb logcat -d < /dev/null 2>/dev/null | grep -q "$PKG.*refused to die"; then
        started=1
        break
    fi
    [ $try = 1 ] && echo "The app didn't start on the watch (a hung copy of it?); trying again in 15 s..." && sleep 15
done
adb shell input keyevent KEYCODE_HOME < /dev/null > /dev/null 2>&1
if [ $started = 0 ]; then
    if adb logcat -d < /dev/null 2>/dev/null | grep -q "$PKG.*refused to die"; then
        echo "FAILED: it installed, but a hung copy of Twangle on the watch won't end and blocks every start:"
        echo "restart the watch (hold both buttons, then Turn off and on again), then run this again"
    else
        echo "FAILED: it installed, but it didn't start on the watch: $(grep -E 'Error|Status' <<< "$out" | head -1)"
    fi
    exit 1
fi
echo "The watch app's release-type build is on the $(device_name "$ANDROID_SERIAL"), and it starts."
