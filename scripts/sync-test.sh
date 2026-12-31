#!/usr/bin/env bash
# Two devices, one account: does what you set on one show up on the other?
# Uses the debug app and the Firebase emulators, never real data.
#
# Before it: `npm run emulators` in firebase/, a phone emulator on port 5554, any other one on 5556, and
# `./gradlew assembleDebug assembleDebugAndroidTest`; for diet also `npm run dev` in backend/ai, for alerts and codes in backend/agent. It replaces all contacts on those two emulators.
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
  log=$(on "$port" shell am instrument -w -e class io.github.tomasmendes94.everything.PlaySteps -e steps "$(base64 -w0)" $APP.test/androidx.test.runner.AndroidJUnitRunner 2>&1)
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

forget_cloud() { curl -s -m 15 -X DELETE 'http://localhost:8080/emulator/v1/projects/demo-t/databases/(default)/documents' > /dev/null; }
# The key for backend/share that deploy.sh makes for real. This one is in its dev.mjs.
share_key() {
  curl -s -m 15 -X PATCH -H 'authorization: Bearer owner' -H 'content-type: application/json' -d "{\"fields\":{\"key\":{\"stringValue\":\"$(printf '0%.0s' $(seq 64))\"}}}" \
    'http://localhost:8080/v1/projects/demo-t/databases/(default)/documents/modules/passwords/services/share' > /dev/null
}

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
see Fitness
scroll Set up
wait 2
tap Set up
tap Get started'
check 'sign in and set up' "$start
tap Not now
see Upcoming (2)" "$start
see Upcoming (2)"

local all='open
see Fitness
scroll All birthdays
tap All birthdays'
check 'tablet marks a birthday as sent: the phone shows it, and its reminder goes away' "open
shade
see *Ana Costa's birthday is today
wait 8
gone *Ana Costa's birthday is today
back
scroll Sent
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
see Fitness
scroll All birthdays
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

# Today says Weight too, so wait until Health is there.
local home='open
tap Open
see =Week
wait 1'
check 'phone logs a meal: the tablet shows it' "open
tap Sign in with Google
tap Log a meal
type 0=Lentil soup
type 1=320
tap Save meal
see [320 kcal eaten
wait 3" "open
tap Sign in with Google
see [320 kcal eaten
tap Open
see Lentil soup"

check 'tablet plans a meal from its foods: the phone logs it as eaten, and the tablet sees that' "$home
see Grilled hake
see Planned · 355 kcal
tap [Log Grilled hake]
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
type 1=Rice
type 2=150
type 3=195
see Total: 355 kcal
tap Save meal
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
wait 12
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
scroll Run 5 km
see Run 5 km" "$home
tap [Plan activity]
type 0=Run 5 km
tap =Save
see Run 5 km
wait 3"

  # A screenshot is as good as a photo: the AI here gives a made-up answer.
  on $phone shell 'mkdir -p /sdcard/Pictures; rm -f /sdcard/Pictures/meal*.png; screencap -p /sdcard/Pictures/meal$(date +%s).png; content call --uri content://media --method scan_volume --arg external_primary' > /dev/null
check 'a meal from a photo: the phone corrects the estimate, and the tablet shows the result' "$home
tap [Add to Breakfast]
tap Choose photo
tap [Photo taken
maybe =Done
type 1=with butter
tap Estimate before saving
see Total: 572 kcal
tap =Grilled chicken
type 3=75
see Total: 447 kcal
tap Save meal
see Grilled chicken with rice
wait 3" "open
wait 20
tap Open
see Grilled chicken with rice
see 447 kcal"

check 'a meal typed in shorthand: the phone estimates it, and the tablet shows the result' "$home
scroll [Add to Snacks]
tap [Add to Snacks]
type 0=150g chicken, rice, olive oil
tap Estimate before saving
see Total: 572 kcal
tap Save meal
scroll 150g chicken
see 150g chicken, rice, olive oil
wait 3" "open
wait 20
tap Open
scroll 150g chicken
see 150g chicken, rice, olive oil
see *572 kcal"

check 'a meal saved without waiting: its calories come by themselves, on both devices' "$home
tap [Add to Lunch]
type 0=two bifanas
tap Save meal
scroll two bifanas
see two bifanas
gone Estimating
never Could not estimate
wait 3" "open
wait 20
tap Open
scroll two bifanas
see two bifanas
gone Estimating
never Could not estimate"

check 'a meal saved without a connection: it waits, and gets its calories when there is one' "$home
shell cmd connectivity airplane-mode enable
wait 3
tap [Add to Dinner]
type 0=bacalhau com natas
tap Save meal
scroll bacalhau
see Estimating
shell cmd connectivity airplane-mode disable
wait 25
gone Estimating
never Could not estimate
wait 3" "open
wait 45
tap Open
scroll bacalhau
see bacalhau com natas
gone Estimating
never Could not estimate"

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
see Fitness
wait 8
scroll Tip of the week
see Tip of the week
wait 2
scroll Got it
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
see Log a meal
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
see 79.8 kg
wait 3" "home
wait 35
$home
tap =Weight
see *79.8 kg"
  real_clock $phone
}

# agent <tool> <JSON>: what an agent does, without MCP
agent() { curl -s -m 40 -X POST "http://localhost:8788/$1" -H "authorization: Bearer ${3:-read}" -d "$2"; }

# that <what> <command>: for what cannot be seen on a screen
that() {
  local what=$1; shift; checks=$((checks + 1))
  if "$@"; then echo "PASS  $checks. $what"; else echo "FAIL  $checks. $what"; failed=1; fi
}
# Android writes down for each notification whether it vibrated, made a sound and lit up. Counts the alerts with a sound.
sounds() { on $phone shell logcat -d -b events | grep notification_alert | grep 'alerts|' | grep -cE ',[01],1,[01],[0-9]+,[0-9]+\]'; }
# Without the test app, because Android stops T, and with it an alarm, when that starts.
screen() { on $phone shell 'rm -f /sdcard/screen.xml; uiautomator dump /sdcard/screen.xml > /dev/null; cat /sdcard/screen.xml'; }
stop_alarm() {
  local at; at=$(screen | grep -oE 'text="Stop"[^>]*bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | grep -oE '[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | tr -c '0-9\n' ' ')
  [ -n "$at" ] && set -- $at && on $phone shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)) && sleep 3
}
# T plays an alarm itself, so this asks Android what is really playing at the volume of alarms.
# The columns: active, client, and further on the stream type (4 is alarms).
ringing() { on $phone shell dumpsys media.audio_flinger | grep -qE '^ +[0-9]+ +yes +[0-9]+/ +[0-9]+ .* (44100|48000) +4 '; }
alarm_sound() { on $phone shell "settings get system $1" | tr -d '\r'; }

test_arrange() {
  forget_cloud
  prepare $phone & prepare $tablet & wait
check 'the bar: on the phone and on the tablet it goes to a module, a group and all of them' 'open
tap Sign in with Google
see Fitness
shot today
tap =Reading
see Audiobooks
see Books
tap =Money
gone [Back]
tap =All
see Birthdays
shot all
tap Birthdays
see Get started
gone =Reading
back
tap =Today
see Fitness' 'open
tap Sign in with Google
see Fitness
shot today
tap =Reading
see Audiobooks
tap =All
see Birthdays
shot all
back
see Fitness'

check 'a card in one line, a module that is hidden, and a card with fewer figures: only on the phone, also after a restart' 'open
tap [Arrange Today]
shot arrange
tap [Options for Passwords]
tap Hidden
see Only under All
back
tap [Options for Health]
tap Steps
shot module
back
back
gone Passwords
gone Steps
see Usual daily burn
tap [Arrange Today]
tap Full
tap One line
back
see ~0 kcal eaten|Time to weigh yourself
gone Fitness' 'open
wait 5
see Fitness
see Passwords
see Steps'

check 'the phone still has it, and finds the hidden module; the tablet copies it' 'open
see ~0 kcal eaten|Time to weigh yourself
gone Passwords
tap =All
scroll Hidden (1)
gone Passwords
open
tap =All
type 0=passw
tap Passwords
gone =Edit
back' 'open
tap [Settings]
shot settings
tap =Copy
tap Replace
back
see ~0 kcal eaten|Time to weigh yourself
gone Passwords'

check 'a group of your own in the bar, in the place of another module' 'open
tap =All
tap [Arrange the bar and groups]
tap [Take Money out]
tap New group
type 0=Admin
tap Save
scroll =Admin
shot bar
tap Add to the bar
tap =Admin
see [Take Admin out]
wait 1
back
tap =Admin
gone =Money' 'open
see =Money'

check 'the bubble inside T opens a module and goes where you drag it' 'open
tap [Settings]
scroll Bubble
tap Bubble
tap Inside T
back
back
tap [T bubble]
see Log a meal
gone Passwords
shot bubble
tap Log a meal
see Estimate
back
drag [T bubble]=20 30
left [T bubble]
tap [T bubble]
see Log a meal
back' 'open
see ~0 kcal eaten|Time to weigh yourself
never [T bubble]'

  on $phone shell "appops set $APP SYSTEM_ALERT_WINDOW allow"
check 'the bubble over other apps: it opens T' 'open
tap [Settings]
scroll Bubble
tap Bubble
shot where
tap Over other apps
home
left [T bubble]
drag [T bubble]=80 60
drag [T bubble]=30 25
left [T bubble]
tap [T bubble]
shot over
tap Open T
see Bubble
home
see [T bubble]' 'open
see ~0 kcal eaten|Time to weigh yourself'
  # Android stops T when the test app ends, so T starts again here, and then another app is in front.
  on $phone shell "am start -W -n $APP/io.github.tomasmendes94.everything.MainActivity; sleep 2; input keyevent HOME; sleep 15" > /dev/null
  local pid; pid=$(on $phone shell pidof $APP | tr -d '\r')
  that 'Android keeps T for the bubble, without a service' eval '[ -n "$pid" ] && [ "$(on $phone shell dumpsys activity processes | grep -c hasOverlayUi=true)" -gt 0 ]'
  on $phone shell "am kill $APP; am kill-all" > /dev/null; sleep 2
  that 'nor stops it when it makes room' eval '[ -n "$pid" ] && [ "$(on $phone shell pidof $APP | tr -d "\r")" = "$pid" ]'
  on $phone shell "appops set $APP SYSTEM_ALERT_WINDOW default"
}

test_alerts() {
  prepare $phone & prepare $tablet & wait
  forget_cloud # after it, because a T that is still signed in registers its device again
  on $phone shell "setprop debug.t.device emulator-$phone; appops set $APP USE_FULL_SCREEN_INTENT allow"
check 'sign in: there are no alerts yet' 'open
tap Sign in with Google
see Fitness
scroll All alerts
see None in the last 30 days
wait 5' 'open
tap Sign in with Google
see Fitness
wait 3'

  on $phone shell "logcat -b events -c; am start -n $APP/io.github.tomasmendes94.everything.MainActivity > /dev/null; sleep 5; input keyevent HOME; am kill $APP"
  that 'only the phone gets a push message' grep -q '"devices":1,' <<< "$(agent send_alert '{"title":"Disk nearly full","text":"3 GB left","source":"PC check"}')"
  sleep 8
  that 'it makes a sound, with T closed' eval '[ "$(sounds)" = 1 ]'
check 'an alert reaches the phone while T is closed, and the tablet shows it without a notification' 'shade
see Disk nearly full' 'open
see Disk nearly full
shade
never *3 GB left
back'

  on $phone shell "logcat -b events -c; am start -n $APP/io.github.tomasmendes94.everything.MainActivity > /dev/null; sleep 5; input keyevent HOME"
  agent send_alert '{"title":"Report is ready","priority":"low"}' > /dev/null; sleep 5
  that 'a low one makes no sound' eval '[ "$(sounds)" = 0 ] && on $phone shell dumpsys notification --noredact | grep -q "Report is ready"'

  on $phone shell "cmd audio set-ringer-mode SILENT; cmd notification set_dnd priority; input keyevent SLEEP"
  agent send_alert '{"title":"Server is down","text":"No answer for 10 minutes","priority":"alarm","link":"https://example.com/status"}' > /dev/null; sleep 6
  that 'an alarm rings, with the phone on silent and Do Not Disturb' ringing
  that 'the alarm is on the screen of the sleeping phone' eval 'screen | grep -q "Server is down.*No answer for 10 minutes"'
  that 'Stop ends it' eval 'stop_alarm && ! ringing'

  local tune ringtone; tune=$(alarm_sound alarm_alert) ringtone=$(alarm_sound ringtone)
  on $phone shell "settings delete system alarm_alert" > /dev/null
  agent send_alert '{"title":"No tune","priority":"alarm"}' > /dev/null; sleep 5
  that 'without an alarm sound on the phone, it rings with the ringtone' ringing
  on $phone shell "settings delete system ringtone" > /dev/null
  local leak; leak=$(agent send_alert '{"title":"Water leak","priority":"alarm"}' | grep -oE '"id":"[^"]+' | cut -d'"' -f4); sleep 5
  that 'without a ringtone either, it beeps' ringing
  that 'the alarm before it stays as a notification' eval 'on $phone shell dumpsys notification --noredact | grep -q "No tune"'
  sleep 40
  that 'it still rings after a while, with T closed' ringing
  # Not as root: Android then ignores it.
  on $phone shell "su shell settings put system alarm_alert '$tune'; su shell settings put system ringtone '$ringtone'"
  on $phone shell "am broadcast -n $APP/io.github.tomasmendes94.everything.core.reminders.StopRingingReceiver --es reminder_id 'alerts|$leak'" > /dev/null; sleep 4
  that 'after five minutes the alarm is an ordinary notification' eval '! ringing && on $phone shell dumpsys notification --noredact | grep -q "Water leak"'
  on $phone shell "cmd audio set-ringer-mode NORMAL; cmd notification set_dnd off"

check 'opened on the tablet: they are not new on the phone, and its notifications go away' 'home
shade
wait 12
gone Water leak
gone Disk nearly full
open
see Fitness
never Water leak' 'open
tap Water leak
see [New]
see Open example.com
wait 6'
  that 'an agent reads the alerts back, newest first' grep -qE '"title":"Water leak".*"seen":true.*"title":"Disk nearly full"|"seen":true.*"title":"Water leak".*"title":"Disk nearly full"' <<< "$(agent read_data '{"module":"alerts","collection":"alerts","from":"2026-01-01"}')"
}

# get_code <service>, and sms <text>: from a number that is not in the contacts
get_code() { agent get_code "{\"service\":\"$1\",\"source\":\"Claude\"}" code; }
sms() { on $phone emu sms send 5551234 "$1" > /dev/null; }
# gives <what> <pattern> <service> [<SMS that comes 3 seconds after the question>]
gives() {
  [ -z "${4:-}" ] || { sleep 3; sms "$4"; } &
  local answer; answer=$(get_code "$3"); wait
  that "$1" grep -qE "$2" <<< "$answer"; grep -qE "$2" <<< "$answer" || echo "  $answer"
}

# tap_text <text>: without the test app, because Android stops T when that starts, and T keeps a code only in memory.
tap_text() {
  local at i
  for i in 1 2 3 4; do
    at=$(screen | grep -oE "text=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]" | head -1 | grep -oE '[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | tr -c '0-9\n' ' ')
    [ -z "$at" ] || break
    sleep 1
  done
  [ -n "$at" ] || return 1
  set -- $at; on $phone shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)); sleep 2
}

# Only needs the phone.
test_codes() {
  local reader=$APP/io.github.tomasmendes94.everything.feature.codes.NotificationReader
  prepare $phone
  forget_cloud
  on $phone shell "setprop debug.t.device emulator-$phone; appops set $APP RECEIVE_SENSITIVE_NOTIFICATIONS default; cmd notification disallow_listener $reader"
  that 'sign in' play $phone <<< 'open
tap Sign in with Google
see Fitness
wait 2'
  gives 'nothing is given while it is off' 'switch it on' Shop
  that 'switched on, it says what Android has to allow' play $phone <<< 'open
tap [Settings]
scroll Installed version
tap [Agents can ask for codes]
scroll Installed version
see T cannot read codes that come by SMS
see T cannot read codes from other apps
shot codes
wait 3'
  on $phone shell "pm grant $APP android.permission.RECEIVE_SMS; input keyevent HOME; am kill $APP"

  gives 'an SMS that comes after the question, with T closed' '"code":"482913".*"named":true' Shop 'Your Shop code is 482913'
  gives 'the same code is not given again' 'No code came' Shop
  sms 'Your code is 120934'; sleep 4
  gives 'an SMS that came before the question, and does not say from whom' '"code":"120934".*"named":false' Shop
  gives 'a code for a payment is not given by itself' 'about a payment' Shop 'Code 771204 to confirm your purchase of 25.00 EUR at Shop'
  on $phone shell cmd statusbar expand-notifications; sleep 2
  that 'T asks you' tap_text 'Claude asks for a code for a payment'
  # Android has put it in a bundle with the alerts, and that only opens T.
  that 'Today has it too' tap_text 'Look'
  that 'you see the message' eval 'screen | grep -q "Code 771204 to confirm your purchase of 25.00 EUR at Shop"'
  mkdir -p $OUT && on $phone exec-out screencap -p > $OUT/codes-payment.png
  that 'you approve' tap_text 'Give the code'
  that 'it says so' eval 'screen | grep -q "Approved. Claude gets the code when it asks again"'
  gives 'approved, the agent gets it when it asks again' '"code":"771204"' Shop
  on $phone shell input keyevent BACK
  { sleep 6; on $phone shell monkey -p $APP -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; tap_text 'Look'; tap_text 'Give the code'; } &
  gives 'approved while the agent waits, it gets the code at once' '"code":"660912"' Shop 'Code 660912 to confirm your purchase of 27.00 EUR at Shop'
  on $phone shell input keyevent BACK
  gives 'another payment is asked again' 'about a payment' Shop 'Code 882315 to confirm your purchase of 30.00 EUR at Shop'
  on $phone shell cmd statusbar expand-notifications; sleep 2
  that 'T asks again' tap_text 'Claude asks for a code for a payment'
  tap_text 'Look'
  that 'you refuse' tap_text 'Refuse'
  gives 'refused, it is never given' 'No code came' Shop

  on $phone shell "pm revoke $APP android.permission.RECEIVE_SMS; cmd notification allow_listener $reader"; sleep 3
  gives 'Android hides a code in a notification' 'No code came' Shop 'Your Shop code is 334455'
  on $phone shell appops set $APP RECEIVE_SENSITIVE_NOTIFICATIONS allow; sleep 3
  gives 'after the command, the code that Android hid' '"code":"334455".*"named":true' Shop
  gives 'a code from a new notification' '"code":"556677".*"named":true' Shop 'Your Shop code is 556677'
  that 'you are told who asked' eval 'on $phone shell dumpsys notification --noredact | grep -q "Claude asks for the code from Shop"'
  that 'no code is in the cloud' eval '! curl -s -m 15 -H "authorization: Bearer owner" "http://localhost:8080/v1/projects/demo-t/databases/(default)/documents/modules/alerts/alerts?pageSize=100" | grep -qE "482913|120934|771204|660912|882315|334455|556677"'
}

# What must be in no document, log or notification. All made up.
MASTER='correct horse battery' NEW_MASTER='purple engine seven'
SECRETS='harbour|Never-Saved|Kite-Lantern|Phone-Version|Tablet-Version|From-The-File|correct horse|purple engine'
sheet_code() { on $phone exec-out cat /sdcard/Android/data/$APP/files/code.txt; }
make_vault="see Do you have
type 0=$MASTER
type 1=$MASTER
tap =Next
see Your recovery code
code
tap I have it on paper
groups
tap Make the vault
see No logins yet"

test_passwords() {
  prepare $phone & prepare $tablet & wait
  forget_cloud
  for port in $phone $tablet; do on $port shell "setprop debug.t.screenshots 0; logcat -G 16M; logcat -c; rm -f /sdcard/Download/*.kdbx /sdcard/Download/logins*.csv"; done
  local start='open
see Fitness
scroll Audiobooks
wait 2
tap Locked
see Your passwords are locked'
  local unlock="$start
type 0=$MASTER
tap =Open"
  local signed_in='open
tap Sign in with Google
see Fitness
scroll Audiobooks
wait 2'

check 'the phone makes a vault with a login' "$signed_in
tap Not set up yet
$make_vault
tap [New login]
type 0=Harbour Library
type 1=ana.harbour@example.com
type 2=Kite-Lantern-1
type 3=harbour.example.com
scroll =Save
tap =Save
see Harbour Library
wait 3" "$signed_in"
  that 'a login and a dialog on it are kept out of screenshots and of the recent apps' play $phone <<< "$unlock
tap Harbour Library
secure 1
scroll Delete login
tap Delete login
see Delete this login?
secure 2
tap Cancel"
  # The newest session of Android's own password manager. Only an emulator with Google's services has one, for any field that it hears of.
  newest() { on $phone shell dumpsys autofill | grep -m1 -oE '^ *2[0-9]{3}-[^ ]* - id=[0-9]+'; }
  local before; before=$(newest)
  that 'you type the master password and a login' play $phone <<< "$start
tap Master password
type 0=$MASTER
tap =Open
tap [New login]
tap Title
wait 1
tap =Password
wait 2"
  that 'the password manager of Android heard of none of these fields' test "$before" = "$(newest)"

check 'the tablet opens it with the master password, not with another one' 'home' "$start
type 0=not this one either
tap =Open
see That is not your master password
type 0=$MASTER
tap =Open
tap Harbour Library
see ana.harbour@example.com
tap [Show password]
see Kite-Lantern-1"

check 'a password changed on the phone shows on the tablet, with the old one' "$unlock
tap Harbour Library
tap =Edit
type 2=Kite-Lantern-2
scroll =Save
tap =Save
see Until
wait 3" "$unlock
tap Harbour Library
see Until
tap [Show password]
see Kite-Lantern-2
tap [Show old password]
see Kite-Lantern-1"

  # First the tablet and then the phone, so that the phone has the newest version, which comes first.
  that 'the tablet changes it while it is offline' play $tablet <<< "shell cmd connectivity airplane-mode enable
wait 3
$unlock
tap Harbour Library
tap =Edit
type 2=Tablet-Version-1
scroll =Save
tap =Save
see harbour.example.com
wait 2"
  that 'the phone changes it too' play $phone <<< "$unlock
tap Harbour Library
tap =Edit
type 2=Phone-Version-1
scroll =Save
tap =Save
see harbour.example.com
wait 3"
check 'both versions show on both devices, and the one that the tablet keeps is on both' "$unlock
see Two versions
gone Two versions
tap Harbour Library
tap [Show password]
see Phone-Version-1" "shell cmd connectivity airplane-mode disable
$unlock
see Two versions
wait 5
tap Harbour Library
see Choose a version
never Phone-Version-1
tap Show the passwords
see Phone-Version-1
see Tablet-Version-1
tap Keep this one
tap [Show password]
see Phone-Version-1
tap [Show old password]
see Tablet-Version-1
wait 3"

  local code; code=$(sheet_code)
  on $phone shell pm clear $APP > /dev/null
  that 'the phone is wiped: the vault comes back with only the recovery sheet' play $phone <<< "$signed_in
tap Locked
tap Use the recovery code
type 0=$(tr 'A-Z-' 'a-z ' <<< "$code")
tap =Open
see The recovery code opened your vault
type 0=$NEW_MASTER
type 1=$NEW_MASTER
tap =Save
tap Harbour Library
tap [Show password]
see Phone-Version-1
wait 3"
  unlock=${unlock/$MASTER/$NEW_MASTER}
check 'the new master password works on both, the old one not' "$start
type 0=$MASTER
tap =Open
see That is not your master password
type 0=$NEW_MASTER
tap =Open
see Harbour Library" "$start
wait 5
type 0=$NEW_MASTER
tap =Open
see Harbour Library"

check 'the phone takes out the other devices: the tablet is refused' "$unlock
tap [Password settings]
scroll Take out the other
scroll Take out the other
tap Take out the other
tap =Start
see Your recovery code
code
tap I have it on paper
groups
tap =Next
type 0=$NEW_MASTER
tap Sign in and take them out
see The other devices are out" "$unlock
see Harbour Library
wait 40
see Your passwords are locked
open
see T's data is closed to this sign-in
see =Locked"
  local newer; newer=$(sheet_code)
  that 'signed out, it still opens from its shortcut, with what it had' play $tablet <<< "shell am start -a android.intent.action.VIEW -n $APP/io.github.tomasmendes94.everything.MainActivity --es shortcut_route passwords/home
type 0=$NEW_MASTER
tap =Open
see Harbour Library"
check 'the tablet comes back with a sign-in and the master password; only the new sheet works' "$start
tap Use the recovery code
type 0=$code
tap =Open
see That is not the recovery code
type 0=$newer
tap =Open
see The recovery code opened your vault" "open
tap Sign in with Google
see Fitness
scroll Audiobooks
wait 2
tap Locked
type 0=$NEW_MASTER
tap =Open
tap Harbour Library
tap =Edit
type 4=Back again
scroll =Save
tap =Save
see Back again
wait 3"

  that 'a backup, which T reads back' play $phone <<< "$unlock
tap Harbour Library
see Back again
back
tap [Password settings]
scroll Import
scroll =Make
tap =Make
type 0=$NEW_MASTER
tap Choose a place
tap ~(?i)save
see The backup is written, and T read it back: 1 login.
wait 3"
  local screen_off='shell input keyevent SLEEP
wait 2
shell input keyevent WAKEUP
wait 1
shell wm dismiss-keyguard
wait 1'
  local file; file=$(on $phone shell 'md5sum /sdcard/Download/*.kdbx')
  local to_backup="$unlock
tap [Password settings]
scroll Import
scroll =Make
tap =Make
type 0=$NEW_MASTER
tap Choose a place
see ~(?i)save
wait 1
$screen_off"
  local no_backup="see Your passwords are locked
type 0=$NEW_MASTER
tap =Open
see The vault was locked while you chose the place"
  that 'the vault locks while you choose a place: no backup, in a new file' play $phone <<< "$to_backup
tap ~(?i)save
$no_backup"
  that '... and not over the one that was there' play $phone <<< "$to_backup
tap T passwords
tap ~(?i)save
maybe ~(?i)ok
$no_backup"
  that 'the good backup is still the only file, and the same' test "$file" = "$(on $phone shell 'md5sum /sdcard/Download/*.kdbx')"
  that 'no secrets in the cloud, the logs, the notifications or the readable files of T' nothing_leaked
  # The tablet too, or it would put its vault back in the cloud.
  for port in $phone $tablet; do on $port shell pm clear $APP > /dev/null; done
  forget_cloud
  printf 'name,url,username,password,note\nHarbour,https://harbour.example.com/in,ana.harbour@example.com,From-The-File-1,\nHarbour Garden,https://harbour-garden.example.org,ana.harbour@example.com,From-The-File-2,\n' > $OUT/logins.csv
  on $phone push $OUT/logins.csv /sdcard/Download/logins.csv > /dev/null
  on $phone shell 'content call --uri content://media --method scan_volume --arg external_primary' > /dev/null
  local passwords_again="shell am start -a android.intent.action.VIEW -n $APP/io.github.tomasmendes94.everything.MainActivity --es shortcut_route passwords/home
see Search
$screen_off
see Your passwords are locked
type 0=$MASTER
tap =Open
see Search"
  that 'everything is gone, and the backup fills a new vault' play $phone <<< "$signed_in
tap Not set up yet
$make_vault
tap Import a file
tap Choose a file
tap T passwords
type 0=$MASTER
tap Open the file
see That is not the password of this file
type 0=$NEW_MASTER
tap Open the file
tap Import 1 new login
see Added
back
tap Harbour Library
see Back again
tap [Show password]
see Phone-Version-1
wait 3"
  that 'what you typed or opened is gone after a lock, also on a screen under another one' play $phone <<< "${unlock/$NEW_MASTER/$MASTER}
tap Harbour Library
tap =Edit
type 2=Never-Saved-1
$passwords_again
back
see Edit login
tap [Show Password]
see Phone-Version-1
back
back
tap [Password settings]
scroll Import
scroll =Choose
tap =Choose
tap Choose a file
tap logins
see Delete the CSV file
$passwords_again
back
see Choose a backup of T"
  that 'a CSV file: a new login, and one with another password that T asks about; then T deletes the file' play $phone <<< "${unlock/$NEW_MASTER/$MASTER}
tap [Password settings]
scroll Import
scroll =Choose
tap =Choose
tap Choose a file
tap logins
see Delete the CSV file
tap Import 1 new login
see Added
tap =Harbour
tap Take theirs
gone Take theirs
scroll Delete the file
tap Delete the file
see The CSV file is deleted
back
back
tap Harbour Library
tap [Show password]
see From-The-File-1
tap [Show old password]
see Phone-Version-1"
  that 'the CSV file is gone from the phone' eval '! on $phone shell ls /sdcard/Download | grep -q logins'
  that 'a deleted login takes you back to the list' play $phone <<< "${unlock/$NEW_MASTER/$MASTER}
tap Harbour Garden
scroll Delete login
tap Delete login
tap =Delete
see Search
never Harbour Garden"
  code=$(sheet_code)
  that 'offline with the recovery sheet: a new master password can wait, on every screen' play $phone <<< "shell cmd connectivity airplane-mode enable
wait 3
$start
tap Use the recovery code
type 0=$code
tap =Open
see The recovery code opened your vault
type 0=$NEW_MASTER
type 1=$NEW_MASTER
tap =Save
see T got no answer from the cloud, so it is not sure which master password
tap Do this later
tap Harbour Library
see ana.harbour@example.com
shell cmd connectivity airplane-mode disable"
  that 'and still no secrets anywhere' nothing_leaked
}

# The test itself writes what it types to the log, under the names of the test tools.
nothing_leaked() {
  local port found=0 all=$OUT/leaks
  curl -s -m 15 -H 'authorization: Bearer owner' "http://localhost:8080/v1/projects/demo-t/databases/(default)/documents/modules/passwords" > $all-cloud
  curl -s -m 15 -H 'authorization: Bearer owner' "http://localhost:8080/v1/projects/demo-t/databases/(default)/documents/modules/passwords/versions?pageSize=300" >> $all-cloud
  curl -s -m 15 -H 'authorization: Bearer owner' "http://localhost:8080/v1/projects/demo-t/databases/(default)/documents/modules/passwords/devices?pageSize=300" >> $all-cloud
  grep -q '"record"' $all-cloud || { echo '  nothing in the cloud to look at'; return 1; }
  for port in $phone $tablet; do
    on $port shell logcat -d -b all | grep -vE ' (UiObject2|UiDevice|BySelector|ByMatcher|TestRunner|QueryController|InteractionController|Until|WaitMixin|UiAutomation[A-Za-z]*) *: ' > $all-$port-log
    on $port shell dumpsys notification --noredact > $all-$port-notifications
    on $port shell "dumpsys activity activities; dumpsys activity recents" > $all-$port-activities
    on $port shell "cat /dev/null \$(find /data/data/$APP -type f) | strings" > $all-$port-files
  done
  for file in $all-*; do
    grep -iE "$SECRETS" $file | head -3 | cut -c1-200 | sed "s|^|  $file: |" | grep . && found=1
  done
  return $found
}

on $tablet shell 'wm size 1600x2560; wm density 320'
for module in ${@:-birthdays diet alerts codes passwords arrange}; do "test_$module"; done
on $tablet shell 'wm size reset; wm density reset'
exit $failed
