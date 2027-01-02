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
$adb logcat -G 16M
base=https://archive.mozilla.org/pub/fenix/releases
ver=$(curl -fsSL $base/ | grep -oE 'releases/[0-9]+\.[0-9.]+/' | grep -oE '[0-9]+\.[0-9.]+' | sort -V | tail -1)
apk=$(curl -fsSL $base/$ver/android/fenix-$ver-android-x86_64/ | grep -oE 'fenix-[^"<>/]*\.apk' | head -1)
echo "Firefox $ver $apk"; curl -fsSL -o /tmp/firefox.apk "$base/$ver/android/fenix-$ver-android-x86_64/$apk" && $adb install -r -g /tmp/firefox.apk
$adb shell mkdir -p /data/local/tmp/ime-screens
status=0
# 真触摸候选栏的用例要自己一个进程：键盘的画面跟着第一个用例的时钟走，那个用例一结束就不再刷新，后面的用例点到的是几千版以前
# 画的候选，一律点了没反应（52027708193，2026-12-27）。整个类一起跑时把它挪出来单独跑。
apart=aTappedCandidateIsTheOneTheFingerAimedAt
run() {
  case "$2" in
    *.SpaceAfterTypingImeTest) one "$1" "$2" -e notClass "$2#$apart"; one "$1-tap" "$2#$apart" ;;
    *) one "$1" "$2" ;;
  esac
}
one() {
  $adb logcat -c
  $adb shell am instrument -w -r -e realIme true -e class "$2" "${@:3}" "$runner" | tr -d '\r' > "$out/instrument-$1.txt"
  grep -v "^INSTRUMENTATION_STATUS: \(class\|current\|id\|numtests\|test\)=" "$out/instrument-$1.txt" | tail -60
  $adb logcat -d > "$out/logcat-$1.txt"
  grep -E "$(echo "${2##*.}" | cut -d'#' -f1)|SpaceAfterTyping|InputLatency" "$out/logcat-$1.txt" | grep -v "TestRunner: *at " | cut -c1-700 | tail -900
  grep -q "^OK (" "$out/instrument-$1.txt" || status=1
}
echo "== 不带整句模型"; run plain "$1"
$adb exec-out screencap -p > "$out/last-screen.png"
# 测试自己截的图（有的用例才有）。
$adb pull /data/local/tmp/ime-screens "$out/" > /dev/null 2>&1 || true
$adb logcat -d -b crash | tail -80 | tee "$out/crash.log"
exit $status
