#!/usr/bin/env bash
# Runs on the emulator: old APK -> use it -> install new APK over it -> check.
set -u
PKG=com.focusstudy.poc
OUT=upgrade-out
mkdir -p "$OUT"
fail=0
note() { echo "$*" | tee -a "$OUT/report.txt"; }

adb shell settings put global window_animation_scale 0 || true
adb install -r -g out/old.apk | tee -a "$OUT/report.txt"
note "old version: $(adb shell dumpsys package $PKG | grep -m1 versionName)"
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 20
adb exec-out screencap -p > "$OUT/1-old-launch.png"
adb shell uiautomator dump /sdcard/old.xml > /dev/null 2>&1; adb pull /sdcard/old.xml "$OUT/old.xml" > /dev/null 2>&1
note "old app alive: $(adb shell pidof $PKG || echo NO)"
# Let the old app write some state, then close it the way a user would.
adb shell input keyevent KEYCODE_HOME
sleep 3
adb shell am force-stop $PKG

adb logcat -c
adb install -r -g out/new.apk | tee -a "$OUT/report.txt"
if ! adb shell dumpsys package $PKG | grep -q "versionName=0.35.0"; then note "FAIL: new version not installed"; fail=1; fi
note "new version: $(adb shell dumpsys package $PKG | grep -m1 versionName)"
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 25
adb exec-out screencap -p > "$OUT/2-new-launch.png"
adb shell uiautomator dump /sdcard/new.xml > /dev/null 2>&1; adb pull /sdcard/new.xml "$OUT/new.xml" > /dev/null 2>&1
adb logcat -d > "$OUT/logcat-new.txt"
alive=$(adb shell pidof $PKG || true)
note "new app alive: ${alive:-NO}"
[ -n "$alive" ] || { note "FAIL: app is not running after upgrade"; fail=1; }
if grep -E "FATAL EXCEPTION|AndroidRuntime.*$PKG|SQLiteException|Migration|CursorWindow" "$OUT/logcat-new.txt" | grep -v "^.*DEBUG" | head -5 | tee -a "$OUT/report.txt" | grep -q .; then note "FAIL: crash or SQLite error in logcat"; fail=1; fi
if grep -q "الموافقة\|الخصوصية\|أوافق\|موافق" "$OUT/new.xml" 2>/dev/null; then note "OK: consent screen shown after upgrade"; else note "NOTE: consent text not found in UI dump (see screenshot)"; fi
# Second cold start must also work (data written by the new version reopens cleanly).
adb shell am force-stop $PKG
sleep 2
adb logcat -c
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 15
adb exec-out screencap -p > "$OUT/3-second-start.png"
adb logcat -d > "$OUT/logcat-second.txt"
[ -n "$(adb shell pidof $PKG || true)" ] || { note "FAIL: second start not running"; fail=1; }
grep -E "FATAL EXCEPTION" "$OUT/logcat-second.txt" | head -3 | tee -a "$OUT/report.txt" | grep -q . && { note "FAIL: crash on second start"; fail=1; }
note "RESULT fail=$fail"
exit $fail
