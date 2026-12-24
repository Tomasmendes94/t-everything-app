#!/usr/bin/env bash
# Two devices, one account: does what you set on one show up on the other?
# Uses the debug app and the Firebase emulators, never real data.
#
# Before it: `npm run emulators` in firebase/, a phone emulator on port 5554, any other one on 5556, and
# `./gradlew assembleDebug assembleDebugAndroidTest`; for diet also `npm run dev` in backend/ai. It replaces all contacts on those two emulators.
#
# `scripts/sync-test.sh` tests every module; `scripts/sync-test.sh diet` only that one.
set -uo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}/platform-tools/adb"
APP=io.github.tomasmendes94.everything.debug
OUT=build/sync-test
phone=5554 tablet=5556
failed=0 checks=0

on() { local port=$1; shift; "$ADB" -s "emulator-$port" "$@"; }

# play <port> <<< steps: see app/src/androidTest/.../PlaySteps.kt
play() {
  local port=$1 log
  log=$(on "$port" shell am instrument -w -e steps "$(base64 -w0)" $APP.test/androidx.test.runner.AndroidJUnitRunner 2>&1)
  grep -q 'OK (1 test)' <<< "$log" && return
  grep -E 'Step failed|Caused by|Process crashed' <<< "$log" | sort -u | sed "s/^/  emulator-$port: /"
  mkdir -p $OUT && on "$port" exec-out cat "/sdcard/Android/data/$APP/files/failed.png" > "$OUT/$checks-$port-failed.png"
  return 1
}

# check <what> <phone steps> <tablet steps>: both at the same time
check() {
  checks=$((checks + 1))
  play $phone <<< "$2" & local a=$!
  play $tablet <<< "$3" & local b=$!
  local ok=0; wait $a || ok=1; wait $b || ok=1
  if [ $ok = 0 ]; then echo "PASS  $checks. $1"; else
    echo "FAIL  $checks. $1"; failed=1
    # The steps may have stopped while a device was offline.
    for port in $phone $tablet; do on $port shell cmd connectivity airplane-mode disable; done
  fi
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

# set_clock <port> <milliseconds>, and back to the real time
set_clock() { on "$1" shell "settings put global auto_time 0; cmd alarm set-time $2" > /dev/null; }
real_clock() { on "$1" shell "cmd alarm set-time $(date +%s)000; settings put global auto_time 1" > /dev/null; }

forget_cloud() { curl -s -X DELETE 'http://localhost:8080/emulator/v1/projects/demo-t/databases/(default)/documents' > /dev/null; }

test_birthdays() {
  # The birthday reminder comes at 9:00, so it has to be later than that.
  set_clock $phone $(( $(date -u -d 'today 10:00' +%s) * 1000 ))
  local today; today=$(on $phone shell date +%m-%d | tr -d '\r')
  forget_cloud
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

local start='open
tap Sign in with Google
tap Set up
tap Get started'
check 'sign in and set up' "$start
tap Not now
see Upcoming (2)" "$start
see Upcoming (2)"

local all='open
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
  real_clock $phone
}

test_diet() {
  forget_cloud
  prepare $phone & prepare $tablet & wait
  local today; today=$(on $phone shell date '+%a_%-d_%b' | tr -d '\r' | tr _ ' ')
  local monday=$(( $(date -u -d 'next monday 07:59:40' +%s) * 1000 ))

local home='open
tap Open'
check 'phone logs a meal: the tablet shows it' "open
tap Sign in with Google
tap Log a meal
type 0=Lentil soup
type 1=320
tap =Save
see 320 kcal eaten
wait 3" "open
tap Sign in with Google
see 320 kcal eaten
tap Open
see Lentil soup"

check 'tablet plans a meal from its foods: the phone logs it as eaten, and the tablet sees that' "$home
see Grilled hake
see Planned · 355 kcal
tap Grilled hake
see 675 kcal
wait 4" "$home
tap Week
tap [Plan Dinner, $today]
type 0=Grilled hake
tap Enter each food separately
type 1=Hake
type 2=200
type 3=160
tap Add a food
type 4=Rice
type 5=150
type 6=195
see Total: 355 kcal
tap =Save
see Grilled hake
tap Day
see 675 kcal"

check 'copying the week before on both devices, one of them offline, gives each meal once' "$home
tap Week
tap [Week after]
wait 3
shell cmd connectivity airplane-mode enable
wait 2
tap Copy the week before
see 1 item copied
scroll Grilled hake
see Grilled hake
wait 12
shell cmd connectivity airplane-mode disable
wait 12
once Grilled hake" "$home
tap Week
tap [Week after]
wait 7
tap Copy the week before
see 1 item copied
see Grilled hake
wait 20
once Grilled hake"

check 'a weight from the phone is on the tablet, which deletes it again' "$home
tap =Weight
tap Add weight
type 0=80,4
tap =Save
see *80.4 kg
gone *80.4 kg" "$home
tap =Weight
see *80.4 kg
wait 4
tap Add weight
tap =Delete
gone *80.4 kg
wait 3"

check 'an activity planned on the tablet is on the phone' "$home
scroll Planned: Run 5 km
see Planned: Run 5 km" "$home
tap [Plan activity]
type 0=Run 5 km
tap =Save
see Planned: Run 5 km
wait 3"

  # A screenshot is as good as a photo: the AI here gives a made-up answer.
  on $phone shell 'mkdir -p /sdcard/Pictures; rm -f /sdcard/Pictures/meal*.png; screencap -p /sdcard/Pictures/meal$(date +%s).png; content call --uri content://media --method scan_volume --arg external_primary' > /dev/null
check 'a meal from a photo: the phone corrects the estimate, and the tablet shows the result' "$home
tap [Add to Breakfast]
tap Choose a photo
tap [Photo taken
type 1=with butter
tap Estimate calories
see Estimate again
type 3=75
scroll Total: 447 kcal
see Total: 447 kcal
scroll =Save
tap =Save
see Grilled chicken with rice
wait 3" "open
wait 20
tap Open
see Grilled chicken with rice
see 447 kcal"

check 'a meal typed in shorthand: the phone estimates it, and the tablet shows the result' "$home
tap [Add to Snacks]
type 0=150g chicken, rice, olive oil
tap Estimate calories
see Estimate again
scroll Total: 572 kcal
see Total: 572 kcal
scroll =Save
tap =Save
scroll 150g chicken
see 150g chicken, rice, olive oil
wait 3" "open
wait 20
tap Open
scroll 150g chicken
see 150g chicken, rice, olive oil
see *572 kcal"

  # Health Connect is part of Android from version 14 on, so only the phone has it here, as in real life.
  # Access is given on its own screen, because it leaves out the steps of an app that got access through adb.
check 'steps from Health Connect on the phone are on the tablet' "shell am start -a android.health.connect.action.MANAGE_HEALTH_PERMISSIONS --es android.intent.extra.PACKAGE_NAME $APP
maybe =Get started
tap Allow all
wait 2
health steps=8123 minutes=35
open
wait 3
tap Open
tap Balance
see 8,123
wait 3" "open
wait 25
tap Open
tap Balance
see 8,123"

  node scripts/seed-diet.mjs
check 'the tip of the week comes by itself; read on the phone, it is gone on the tablet' "open
see Tip of the week
wait 6
tap Got it
gone Tip of the week
wait 3" "open
see Tip of the week
gone Tip of the week"

# At 7:59 on a Monday, with the clock set by hand: the reminder has to come at 8:00.
check 'a weight typed in the phone'"'"'s notification is on the tablet, and the reminder goes away' "home
shell settings put global auto_time 0
shell cmd alarm set-time $monday
open
see *kcal eaten
home
wait 25
shade
see Time to weigh yourself
tap Enter weight
type 0=a lot
tap [Send]
see *is not a weight
tap Enter weight
type 0=79,8
tap [Send]
see Saved: 79.8 kg
gone Time to weigh yourself
open
see Weight: 79.8 kg
wait 3" "home
wait 35
$home
tap =Weight
see *79.8 kg"
  real_clock $phone
}

on $tablet shell 'wm size 1600x2560; wm density 320'
for module in ${@:-birthdays diet}; do "test_$module"; done
on $tablet shell 'wm size reset; wm density reset'
exit $failed
