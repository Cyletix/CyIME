#!/usr/bin/env bash
# GitHub Actions 模拟器里跑一个仪器测试类，把测试自己的日志留下来。用法：ime-test-ci.sh <完整类名>
set -uo pipefail
out=app/build/reports/ime-test
mkdir -p "$out"
adb="adb -s emulator-5554"
$adb shell settings put global window_animation_scale 0
$adb shell settings put secure show_ime_with_hard_keyboard 1
$adb shell settings put global hide_error_dialogs 1
$adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null
app=$(find app/build/outputs/apk/debug -name '*x86_64*.apk' | head -1)
test_apk=$(find app/build/outputs/apk/androidTest/debug -name '*.apk' | head -1)
$adb install -r -g "$app" && $adb install -r -g "$test_apk" || exit 1
runner=$($adb shell pm list instrumentation | tr -d '\r' | sed -n 's/^instrumentation:\([^ ]*\) (target=com.cyletix.cyime.*/\1/p' | head -1)
echo "$app $test_apk $runner"
$adb logcat -c
$adb shell am instrument -w -r -e realIme true -e class "$1" "$runner" | tr -d '\r' | tee "$out/instrument.txt" | tail -120
$adb exec-out screencap -p > "$out/last-screen.png"
$adb logcat -d -b crash | tail -80 | tee "$out/crash.log"
$adb logcat -d > "$out/logcat.txt"
grep -E "${1##*.}|SpaceAfterTyping|InputLatency|candidate tap" "$out/logcat.txt" | tail -300
grep -q "^OK (" "$out/instrument.txt"
