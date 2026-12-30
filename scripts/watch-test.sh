#!/usr/bin/env bash
# Do the phone and the watch understand each other? Both sides are tested on one emulator of a watch, one after the other,
# because Google Play services has the link between the two only there, and two emulators cannot be paired without the Play Store.
#
# Before it: `npm run emulators` in firebase/, a watch emulator (API 34) on port 5558, and
#   ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :wear:assembleDebugAndroidTest :wear:assembleDebug -Pt.version=0.0.2
#   mkdir -p build/watch-test && cp wear/build/outputs/apk/debug/wear-debug.apk build/watch-test/v2.apk
#   ./gradlew :wear:assembleDebug && cp wear/build/outputs/apk/debug/wear-debug.apk build/watch-test/v1.apk
# It replaces T on that emulator.
set -uo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}/platform-tools/adb"
APP=io.github.tomasmendes94.everything.debug
PKG=io.github.tomasmendes94.everything
OUT=build/watch-test
failed=0 checks=0

on() { "$ADB" -s emulator-5558 "$@"; }
that() {
  local what=$1; shift; checks=$((checks + 1))
  if "$@"; then echo "PASS  $checks. $what"; else echo "FAIL  $checks. $what"; failed=1; fi
}
run() { # run <test class> <arguments>
  local test=$1 log; shift
  log=$(on shell am instrument -w "$@" -e class "$test" $APP.test/androidx.test.runner.AndroidJUnitRunner 2>&1)
  grep -q 'OK (1 test)' <<< "$log" || { grep -vE '^\s+at ' <<< "$log" | head -20; return 1; }
}
# Without a restart of T, which would stop the tile. A real phone does not do that either.
phone_does() { run "$PKG.wear.PhoneSteps#$1" --no-restart "${@:2}"; }
clean() { on uninstall $APP.test; on uninstall $APP; } > /dev/null 2>&1
# Without the test app: what is on the screen, and a tap on it
screen() { on shell 'uiautomator dump /sdcard/screen.xml > /dev/null; cat /sdcard/screen.xml'; }
sees() { for _ in 1 2 3 4 5 6; do screen | grep -qF "$1" && return; sleep 1; done; on exec-out screencap -p > "$OUT/$checks-failed.png"; return 1; }
tap() {
  local at; at=$(screen | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]" | head -1 | grep -oE '[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | tr -c '0-9\n' ' ')
  [ -n "$at" ] && set -- $at && on shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)) && sleep 2
}
version() { on shell dumpsys package $APP | grep -m1 versionName | tr -d '\r ' | cut -d= -f2; }
tile() {
  on shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation "$1" --ecn component "$APP/$PKG.wear.$2" > /dev/null
}
show() { # show <tile>: adds it, and swipes to it
  local index
  index=$(on shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile --ecn component "$APP/$PKG.wear.$1" | grep -oE 'Index=\[[0-9]+' | grep -oE '[0-9]+')
  sleep 2; on shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index "${index:-0}" > /dev/null; sleep 2
}

echo 'The phone side'
clean
# A watch emulator has no network of its own, and the phone side needs the Firebase emulators.
on root > /dev/null; on wait-for-device
on shell "svc wifi enable; cmd wifi connect-network AndroidWifi open" > /dev/null
for _ in $(seq 15); do on shell ip route | grep -q '10\.0\.2\.' && break; sleep 1; done
on install -r -t app/build/outputs/apk/debug/app-debug.apk > /dev/null
on install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk > /dev/null
that 'entries are saved once, counted, and undone' run "$PKG.WatchLinkTest#entriesAreSavedOnceAndUndone"
that 'a saved meal is logged with its foods' run "$PKG.WatchLinkTest#aSavedMealIsLoggedWithItsFoods"
that 'the budget and the bills arrive, without balances' run "$PKG.WatchLinkTest#theBudgetArrivesWithoutBalances"

echo 'The watch side'
clean
on install -r $OUT/v1.apk > /dev/null
on install -r -t wear/build/outputs/apk/androidTest/debug/wear-debug-androidTest.apk > /dev/null
on shell "appops set $APP REQUEST_INSTALL_PACKAGES allow; input keyevent WAKEUP; input keyevent HOME"
tile add-tile CaloriesTile; sleep 2
on shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index 0 > /dev/null; sleep 2
that 'the tile asks for the phone first' sees 'Open T on your phone'
that 'a tap counts at once' eval "tap 'Add 100 kcal' && sees 'Undo 100'"
that 'and waits for the phone' eval 'on shell dumpsys activity service WearableService | grep -q "/entry/"'
that 'the figures of the phone arrive' phone_does day -e eaten 1240
that 'the tile shows them, with the tap not counted twice' sees '1,240'
that 'with what you burned' sees 'of about 1,980 burned'
that 'and the buttons you chose' sees '+300'
that 'the entry no longer waits' eval '! on shell dumpsys activity service WearableService | grep -E "/entry/.*data [0-9]" | grep -qv deleted'
that 'undo takes it off again' eval "tap 'Undo 100' && sees '1,140'"
show MealsTile
that 'the tile offers the meals for this time of day' sees 'Overnight oats'
that 'and the way to the others' sees 'All meals'
that 'a tap logs a meal' eval "tap 'Log Overnight oats, 420 kcal' && sees 'Undo 420'"
that 'undo takes it off again too' eval "tap 'Undo 420' && sees 'All meals'"
that 'all meals are in the list' eval "tap 'All meals' && sees 'Grilled fish'"
that 'and can be logged and undone there' eval "tap 'Grilled fish' && sees 'Undo Grilled fish' && tap 'Undo Grilled fish' && ! screen | grep -q 'Undo Grilled'"
on shell input keyevent HOME
show BudgetTile
that 'the budget waits for the phone' sees 'Open T on your phone'
that 'the phone sends it' phone_does money -e left 41250
that 'the tile shows what is left' sees '412,50'
that 'and the date of the figures' sees 'As of '
that 'a tap opens the bills' eval "tap '2 bills due' && sees 'Water' && on shell input swipe 225 340 225 120 300 && sees 'Internet' && sees 'Overdue since'"
on shell input keyevent HOME
on push $OUT/v2.apk /data/local/tmp/v2.apk > /dev/null
that 'the phone sends version 0.0.2' eval "phone_does update -e apk /data/local/tmp/v2.apk -e code 2 || true"
for _ in $(seq 15); do [ "$(version)" = 0.0.2 ] && break; sleep 1; done
that 'the watch installs it by itself' eval '[ "$(version)" = 0.0.2 ]'
sleep 2
show CaloriesTile
that 'and still knows what you ate' sees '1,140'
on shell am start -n $APP/$PKG.wear.MainActivity > /dev/null; sleep 2
that 'the app offers to undo what you add while it is open' eval "tap '[+]100' && sees 'Undo 100' && tap 'Undo 100' && sees '1,140'"
exit $failed
