#!/usr/bin/env bash
# Two devices, one account: does what you set on one show up on the other?
# Uses the debug app and the Firebase emulators, never real data.
#
# Before it: `npm run emulators` in firebase/, a phone emulator on port 5554, any other one on 5556, and
# `./gradlew assembleDebug assembleDebugAndroidTest`. It replaces all contacts on those two emulators.
set -uo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}/platform-tools/adb"
APP=io.github.tomasmendes94.everything.debug
OUT=build/sync-test
phone=5554 tablet=5556
failed=0

on() { local port=$1; shift; "$ADB" -s "emulator-$port" "$@"; }

# play <port> <<< steps: see app/src/androidTest/.../PlaySteps.kt
play() {
  local port=$1 log
  log=$(on "$port" shell am instrument -w -e steps "$(base64 -w0)" $APP.test/androidx.test.runner.AndroidJUnitRunner 2>&1)
  grep -q 'OK (1 test)' <<< "$log" && return
  grep -E 'Step failed|Caused by|Process crashed' <<< "$log" | sort -u | sed "s/^/  emulator-$port: /"
  mkdir -p $OUT && on "$port" exec-out cat "/sdcard/Android/data/$APP/files/failed.png" > "$OUT/$port-failed.png"
  return 1
}

# check <what> <phone steps> <tablet steps>: both at the same time
check() {
  play $phone <<< "$2" & local a=$!
  play $tablet <<< "$3" & local b=$!
  local ok=0; wait $a || ok=1; wait $b || ok=1
  if [ $ok = 0 ]; then echo "PASS  $1"; else echo "FAIL  $1"; failed=1; fi
}

# contact <port> <account type> <Google's ID> <first name> <last name> <birthday> <number>
contact() {
  local port=$1 raw=content://com.android.contacts/raw_contacts data=content://com.android.contacts/data
  on "$port" shell "
    content insert --uri $raw --bind account_type:s:$2 --bind account_name:s:me ${3:+--bind sourceid:s:$3}
    id=\$(content query --uri $raw --projection _id --sort _id | tail -1 | sed 's/.*_id=//')
    content insert --uri $data --bind raw_contact_id:i:\$id --bind mimetype:s:vnd.android.cursor.item/name --bind data2:s:$4 --bind data3:s:$5
    [ -z '$6' ] || content insert --uri $data --bind raw_contact_id:i:\$id --bind mimetype:s:vnd.android.cursor.item/contact_event --bind data1:s:$6 --bind data2:i:3
    content insert --uri $data --bind raw_contact_id:i:\$id --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:$7 --bind data2:i:2"
}

prepare() {
  local port=$1
  on "$port" install -r -t app/build/outputs/apk/debug/app-debug.apk > /dev/null
  on "$port" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk > /dev/null
  on "$port" root > /dev/null; on "$port" wait-for-device
  on "$port" shell "cmd connectivity airplane-mode disable; settings put global hide_error_dialogs 1; pm clear $APP;
    pm grant $APP android.permission.READ_CONTACTS; pm grant $APP android.permission.WRITE_CONTACTS; pm grant $APP android.permission.POST_NOTIFICATIONS;
    content delete --uri 'content://com.android.contacts/raw_contacts?caller_is_syncadapter=true'" > /dev/null 2>&1
}

setup() {
  local today; today=$(on $phone shell date +%m-%d | tr -d '\r')
  curl -s -X DELETE 'http://localhost:8080/emulator/v1/projects/demo-t/databases/(default)/documents' > /dev/null
  on $tablet shell 'wm size 1600x2560; wm density 320'
  (
    prepare $phone
    contact $phone com.google a1 Ana Costa "1990-$today" 912345678
    contact $phone com.whatsapp '' Ana Costa '' 912345678
    contact $phone com.google b1 Joao Silva 1985-02-10 913000001
    contact $phone com.google b2 Joao Silva '' 913000002
    contact $phone local '' Rui Lopes '' 914000000
  ) &
  ( # The same people in another order, and no WhatsApp: Android gives them other keys.
    prepare $tablet
    contact $tablet local '' Rui Lopes '' 914000000
    contact $tablet com.google b2 Joao Silva '' 913000002
    contact $tablet com.google b1 Joao Silva 1985-02-10 913000001
    contact $tablet com.google a1 Ana Costa "1990-$today" 912345678
  ) &
  wait
}

setup
start='open
tap Sign in with Google
tap Set up
tap Get started'
check 'sign in and set up' "$start
tap Not now
see Upcoming (2)" "$start
see Upcoming (2)"

all='open
tap All birthdays'
check 'tablet marks a birthday as sent: the phone shows it, and its reminder goes away' "open
shade
see *Ana Costa's birthday is today
wait 8
gone *Ana Costa's birthday is today
back
see Sent" "$all
wait 12
tap Ana
tap Mark as sent
see Sent
wait 4"

check 'phone adds a birthday to a contact that is not in Google: the tablet shows it' "$all
tap No birthday
tap Rui
tap Add birthday
tap Day
tap =5
tap Month
tap May
tap =Save
see 5 May
wait 4" "$all
see Upcoming (3)
tap Rui
see 5 May"

check 'tablet hides one of two people with the same name: the phone hides the same one' "$all
see All (3)
see Upcoming (3)
see No birthday (0)" "$all
tap No birthday
hold Joao
tap Hide contact
see No birthday (0)
wait 4"

# Rui is not in Google, so his birthday goes through T's cloud.
check 'both change the same contact, the tablet offline' "$all
tap Rui
tap Mark as sent
see Sent
wait 2" "$all
shell cmd connectivity airplane-mode enable
wait 3
tap Rui
tap =Edit
tap Day
tap =6
tap =Save
see 6 May
wait 2"

check 'the tablet is still offline after a restart, and has its own change' "$all
tap Rui
see 5 May" "$all
tap Rui
see 6 May"

check 'the tablet is online again: both changes are on both devices' "$all
tap Rui
see 6 May
see Sent" "$all
shell cmd connectivity airplane-mode disable
tap Rui
see Sent
see 6 May
wait 5"

check 'phone goes offline, changes a setting, and sends it later' "open
shell cmd connectivity airplane-mode enable
tap All birthdays
tap [Settings]
tap Advance reminder
tap 3 days before
see 3 days before
wait 2
shell cmd connectivity airplane-mode disable
wait 12" "$all
tap [Settings]
see Off
see 3 days before"

on $tablet shell 'wm size reset; wm density reset'
exit $failed
