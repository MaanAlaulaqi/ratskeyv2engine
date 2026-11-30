#!/usr/bin/env bash
# Runs only on a selected Android emulator, not a physical phone.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
serial=${1:-emulator-5556}
[[ $serial == emulator-* ]] || { echo "Select a test emulator serial." >&2; exit 2; }
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
adb="$sdk/platform-tools/adb"
"$adb" -s "$serial" wait-for-device
[[ $("$adb" -s "$serial" shell getprop sys.boot_completed | tr -d '\r') == 1 ]] || { echo "Finish booting the emulator first." >&2; exit 2; }
./gradlew :engine:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
"$adb" -s "$serial" install -r app/build/outputs/apk/debug/ratskeyv2engine-debug.apk
"$adb" -s "$serial" install -r app/build/outputs/apk/androidTest/debug/ratskeyv2engine-debug-androidTest.apk
"$adb" -s "$serial" shell settings put secure show_ime_with_hard_keyboard 1
"$adb" -s "$serial" shell ime enable com.ratskey.v2engine.debug/com.ratskey.v2.ime.RatsKeyIme
"$adb" -s "$serial" shell ime set com.ratskey.v2engine.debug/com.ratskey.v2.ime.RatsKeyIme
result=$("$adb" -s "$serial" shell am instrument -w com.ratskey.v2engine.debug.test/com.ratskey.v2.test.SwipeInstrumentation)
printf '%s\n' "$result"
[[ $result == *"PASS two simultaneously moving fingers"* && $result == *"PASS password"* && $result == *"PASS immediate overlapping tap"* && $result == *"PASS enlarged emoji and Unicode picker controls"* && $result == *"PASS mixed tap and swipe (restart=true)"* && $result == *"PASS automatic word spacing after restart"* && $result == *"PASS consecutive swipe spacing after restart"* && $result == *"PASS Backspace left swipe deletes last word"* && $result == *"PASS held period selects comma"* && $result == *"PASS trackpad clamps and reverses"* && $result == *"PASS trackpad moves between lines"* && $result != *"FAIL:"* ]]
