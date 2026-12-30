#!/usr/bin/env bash
# The QR page: does a login get from T to a web page on a PC, only that one, and is nothing left of it? With made-up logins only.
#
# Before it: as for sync-test.sh, but backend/share does not run yet; wait until the Firebase emulators listen. Start the phone (port 5554) with
# `-camera-back virtualscene`: this puts the QR code on the wall in front of its camera. `npm ci` in backend/share. For the browsers, in a folder outside
# this repo whose path is in T_PC_TOOLS: `npm i playwright jsqr pngjs && npx playwright install chromium firefox`. Chrome is the one of this PC.
#
# `scripts/pc-test.sh` tests everything; `scripts/pc-test.sh page` only that part: page (needs no phone), phone, versions (needs the tablet on 5556 too),
# agents (a login that an agent asks for; needs `npm ci` in backend/agent).
# SHOTS=<folder> makes pictures there.
cd "$(dirname "$0")/.."
# The functions of the other test, without running it.
source <(sed -e '/^on \$tablet shell .wm size 1600/,$d' -e "s|^cd .*|cd '$PWD'|" scripts/sync-test.sh)
OUT=build/pc
MACROS=$(cygpath -m "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}" 2> /dev/null || echo "$ANDROID_HOME")/emulator/resources/macros
mkdir -p $OUT ${SHOTS:-}
rm -f $OUT/qr-*.png
: "${T_PC_TOOLS:?}"

node scripts/pc-test.mjs > $OUT/pc.log 2>&1 &
trap 'curl -s -m 10 localhost:8790/stop' EXIT
for _ in $(seq 40); do grep -q ready $OUT/pc.log && break; sleep 0.25; done
grep -q ready $OUT/pc.log || { cat $OUT/pc.log; exit 1; }

# pc <JavaScript>: runs it on the PC, see pc-test.mjs
pc() { curl -s -m 180 --data-binary "$1" localhost:8790; }
# pc_says <JavaScript> <pattern>: the answer has it
pc_says() { local answer; answer=$(pc "$1"); grep -qE "$2" <<< "$answer" || { echo "  ${answer:0:400}"; return 1; }; }

test_page() {
  that 'Chromium: with the keyboard only, copied, and after 30 seconds nothing is left' pc_says 'return pc.check({})' '^good$'
  that 'Firefox: the same, and it says that the clipboard needs a click' pc_says 'return pc.check({ browser: "firefox" })' '^good$'
  that 'Chrome of this PC' pc_says 'return pc.check({ real: "chrome" })' '^good$'
  that 'a new code every two minutes, the one before it works for another minute, and the page stops after ten' pc_says 'return pc.checkCodes()' '^good$'
  that 'after a sleep of the PC, the login and the old code are over at once' pc_says 'return pc.checkSleep()' '^good$'
  that 'it fits on a small screen' pc_says "return pc.checkSizes('${SHOTS:-$OUT}')" '^good$'
}

passwords="shell am start -a android.intent.action.VIEW -n $APP/io.github.tomasmendes94.everything.MainActivity --es shortcut_route passwords/home"
unlocked="$passwords
see Your passwords are locked
type 0=$MASTER
tap =Open
see Search"
scan="$unlocked
tap [Send to a PC]
see Choose a login"
arrives='await page.waitForSelector("#login:not([hidden])", { timeout: 15000 }); return pc.text()'

# wall <JavaScript>: what the camera of the phone sees, a picture that this makes in `file`. Each has a name of its own: the emulator does not look again
# in a file that it knows.
wall() {
  local picture=$OUT/qr-$(date +%s%N).png
  pc "const file = '$picture'; $1"
  on $phone emu virtualscene-image wall "$(cygpath -m "$PWD" 2> /dev/null || pwd)/$picture" > /dev/null
}
# A page with a fresh code, and that code on the wall. When the camera starts, the emulator can first show the picture from before, and T would take the
# code of that page. So the camera runs for a moment first, unless T uses it now: new_page now.
new_page() {
  wall 'await pc.open(); await pc.qr(file)'
  [ "${1:-}" = now ] && return
  on $phone shell "am start -a android.media.action.STILL_IMAGE_CAMERA; sleep 4; input keyevent HOME; sleep 1" > /dev/null 2>&1
}
# at <name> <command...>: does it when the phone comes to the step `shell touch /sdcard/pc-<name>`
at() {
  local mark=/sdcard/pc-$1; shift
  for _ in $(seq 240); do on $phone shell ls $mark > /dev/null 2>&1 && { "$@"; return; }; sleep 0.3; done
}
phone_does() { that "$1" play $phone <<< "$2"; }

a_vault() {
  # T on the tablet would put a vault of an earlier test back in the cloud.
  on $tablet shell am force-stop $APP > /dev/null 2>&1
  prepare $phone; forget_cloud; share_key
  on $phone shell "setprop debug.t.screenshots $([ -n "${SHOTS:-}" ] && echo 1 || echo 0); logcat -G 16M; logcat -c; pm revoke $APP android.permission.CAMERA; rm -f /sdcard/pc-*
    settings put global stay_on_while_plugged_in 3; input keyevent WAKEUP; wm dismiss-keyguard; settings put system accelerometer_rotation 0; settings put system user_rotation 0" > /dev/null 2>&1
  on $phone emu automation play "$MACROS/Walk_to_image_room" > /dev/null
  # The camera app asks something the first time, and new_page needs it.
  on $phone shell 'for p in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do pm grant com.android.camera2 android.permission.$p; done' > /dev/null 2>&1
  play $phone <<< "shell am start -a android.media.action.STILL_IMAGE_CAMERA
maybe ~(?i)next
wait 1
home"
  phone_does 'a vault with a login, and one that must never go to a PC' "open
tap Sign in with Google
see Fitness
scroll Audiobooks
wait 2
tap Not set up yet
maybe Not set up yet
$make_vault
tap [New login]
type 0=Harbour Library
type 1=ana.harbour@example.com
type 2=Kite-Lantern-1
type 3=harbour.example.com
scroll =Save
tap =Save
see Harbour Library
tap [New login]
type 0=Harbour Bank
type 1=ana.harbour@example.com
type 2=Kite-Lantern-2
scroll Never send to a PC
tap [Never send to a PC]
scroll =Save
tap =Save
see Harbour Bank
wait 3"
}

test_phone() {
  local waiting id sealed='[A-Za-z0-9_-]{1024}' # a snapshot has only the start of a long text
  a_vault
  wall 'pc.picture(file, "https://example.com/table/7")'
  at seen new_page now & waiting=$!
  phone_does "T asks for the camera; another QR code is not one of T's; then the code of the page" "$unlocked
shot t-0-home
tap [Send to a PC]
see On the PC, open this page
shot t-1-ask
tap Use the camera
wait 4
tap ~(?i)while using the app
see That QR code is not one of T’s.
never https://example.com
shot t-2-other-code
shell touch /sdcard/pc-seen
see Choose a login
see Left out: 1 login marked “Never send to a PC”
see Harbour Library
never Harbour Bank
shot t-3-choose
type 0=bank
see Nothing found"
  wait $waiting

  # The page is kept from asking, so that the login stays in the service for a moment.
  new_page
  at approve pc 'await page.route("**/take", (route) => route.abort())' & waiting=$!
  phone_does 'not without the master password, although the vault is open; with it, the login goes' "$scan
tap Harbour Library
see The PC gets the username and password of “Harbour Library”.
$([ -n "${SHOTS:-}" ] || echo 'secure 1')
wait 1
shot t-4-approve
type 0=not this one either
tap Approve
see That was not right, so nothing was sent
shot t-5-wrong
type 0=$MASTER
shell touch /sdcard/pc-approve
wait 2
tap Approve
see It shows on the PC within a few seconds
shot t-6-sent"
  wait $waiting
  rm -f $OUT/*.heapsnapshot
  pc 'return pc.heap("build/pc/held.heapsnapshot")' > /dev/null
  id=$(pc 'return (await pc.code()).split(".")[1]')
  that 'the service has it now: its memory shows the ID and something encrypted' eval 'grep -q -- "$id" $OUT/held.heapsnapshot && grep -qE "$sealed" $OUT/held.heapsnapshot'
  that '... and nothing readable of the login' eval '! grep -qiE "$SECRETS" $OUT/held.heapsnapshot'
  pc 'await page.unroute("**/take")'
  that 'the page shows this login' pc_says "$arrives" 'Harbour Library'
  that '... with its username, and no password before you ask for it' pc_says 'return /ana.harbour@example.com/.test(await pc.text()) && !/Kite/.test(await pc.html())' true
  that 'Show gives the password' pc_says 'await page.getByLabel("Show password").click(); return pc.text()' 'Kite-Lantern-1'
  that 'after 30 seconds nothing is left in the page' pc_says 'await page.waitForSelector("#over:not([hidden])", { timeout: 35000 }); return !/harbour|kite/i.test(await pc.html())' true
  pc 'return pc.heap("build/pc/after.heapsnapshot")' > /dev/null
  that 'the service has forgotten it' eval '[ -s $OUT/after.heapsnapshot ] && ! grep -qiE -e "$id|$sealed|$SECRETS" $OUT/after.heapsnapshot'

  new_page; pc 'await pc.close()'; sleep 16
  at old new_page now & waiting=$!
  phone_does 'a code that is too old: T says so, and keeps the login for the next code' "$scan
tap Harbour Library
see The PC gets the username
type 0=$MASTER
tap Approve
see That code is too old, so nothing was sent.
see For “Harbour Library”
wait 8
see That code is too old, so nothing was sent.
shot t-7-too-old
shell touch /sdcard/pc-old
see The PC gets the username and password of “Harbour Library”.
type 0=$MASTER
tap Approve
see It shows on the PC within a few seconds"
  wait $waiting
  that 'and there it is' pc_says "$arrives" 'Harbour Library'

  new_page
  phone_does 'without a connection nothing goes, and when it is back it does' "$scan
tap Harbour Library
see The PC gets the username
shell cmd connectivity airplane-mode enable
wait 3
type 0=$MASTER
tap Approve
see T has no connection, so nothing was sent.
shot t-8-offline
shell cmd connectivity airplane-mode disable
wait 8
type 0=$MASTER
tap Approve
see It shows on the PC within a few seconds"
  on $phone shell cmd connectivity airplane-mode disable
  that 'and there it is' pc_says "$arrives" 'Harbour Library'

  new_page
  phone_does 'turned, it stays where it was; back goes one step back; after a lock you start again' "$scan
tap Harbour Library
see The PC gets the username
shell settings put system user_rotation 1
wait 3
see The PC gets the username
shell settings put system user_rotation 0
wait 3
back
see Choose a login
tap Harbour Library
see The PC gets the username
shell input keyevent SLEEP
wait 2
shell input keyevent WAKEUP
wait 1
shell wm dismiss-keyguard
see Your passwords are locked
type 0=$MASTER
tap =Open
see Choose a login
never The PC gets the username"
  that 'nothing went to the PC in all this' pc_says 'return pc.text()' 'Waiting for T'
  that 'the log of the service has nothing but its address' eval '[ "$(pc "return pc.log()")" = http://localhost:8789 ]'
  tablet=$phone
  that 'and T left nothing in the cloud, the logs, the notifications or its readable files' nothing_leaked
  tablet=5556
}

# A login that was changed on two devices apart.
test_versions() {
  a_vault; prepare $tablet
  on $phone shell pm grant $APP android.permission.CAMERA
  local change='tap Harbour Library
tap =Edit
type 2=Kite-Lantern-NEW
scroll =Save
tap =Save
see Until
wait 3'
  that 'the tablet changes it without a connection' play $tablet <<< "open
tap Sign in with Google
see Fitness
$unlocked
see Harbour Library
wait 3
shell cmd connectivity airplane-mode enable
wait 3
${change/NEW/3}"
  phone_does 'the phone changes it too' "$unlocked
${change/NEW/4}"
  that 'the tablet has a connection again' play $tablet <<< "shell cmd connectivity airplane-mode disable
wait 3
$unlocked
see Two versions
wait 3"
  new_page
  phone_does 'a login with two versions: first you choose one, and that one goes' "$scan
see Two versions
wait 3
tap Harbour Library
see Choose a version
tap Show the passwords
see Kite-Lantern-3
tap Keep this one
see harbour.example.com
back
see Choose a login
tap Harbour Library
see The PC gets the username and password of “Harbour Library”.
type 0=$MASTER
tap Approve
see It shows on the PC within a few seconds"
  pc "$arrives" > /dev/null
  that 'the PC has the one that was chosen' pc_says 'await page.getByLabel("Show password").click(); return pc.text()' 'Kite-Lantern-[34]'
}

# An agent on the PC asks for a login (.claude/skills/logins), and the phone answers.
test_agents() {
  local agent=.claude/skills/logins/logins.mjs asking browser
  export T_AGENT_DEV=1 T_AGENT_HEADLESS=1 T_AGENT_KEY=$OUT/agent-key.pem
  rm -f $OUT/agent-*; cp scripts/agent-page.html $OUT/agent-page.html
  node backend/agent/dev.mjs > $OUT/agent-service.log 2>&1 & local service=$!
  node -e "require('http').createServer((q,a)=>a.setHeader('content-type','text/html').end(require('fs').readFileSync('$OUT/agent-page.html'))).listen(8791)" & local site=$!
  # asks <site>: as the program does. What came goes to a file.
  asks() { node --input-type=module -e "import { ask } from './$agent'; try { console.log(JSON.stringify(await ask({ site: '$1' }, 'Claude'))) } catch (e) { console.log(e.message) }; process.exit(0)" > $OUT/agent-answer.txt 2>&1; }
  # Every play stops T, and Android then drops its notifications. So the question comes when the phone is there: `at ask asks <site>`.
  local asked="home
shell touch /sdcard/pc-ask
wait 6
shade
tap Claude asks for a login
see Your passwords are locked
type 0=$MASTER
tap =Open"
  noticed() { for _ in $(seq 20); do on $phone shell dumpsys notification --noredact | grep -q 'Claude asks for a login' && return; sleep 1; done; return 1; }

  a_vault
  on $phone shell "pm grant $APP android.permission.CAMERA; setprop debug.t.device emulator-$phone"
  node $agent pair > /dev/null 2>&1
  asks https://harbour.example.com
  that 'before the phone knows this PC, nobody is asked' grep -q 'No phone could be asked' $OUT/agent-answer.txt
  wall "pc.picture(file, $(node --input-type=module -e "import { pairText } from './$agent'; import { createPrivateKey } from 'node:crypto'; import { readFileSync } from 'node:fs'; console.log(JSON.stringify(pairText(createPrivateKey(readFileSync('$T_AGENT_KEY')), 'Desk PC')))"))"
  on $phone shell "am start -a android.media.action.STILL_IMAGE_CAMERA; sleep 4; input keyevent HOME; sleep 1" > /dev/null 2>&1
  phone_does 'the phone scans the code of this PC, once' "$unlocked
tap [Password settings]
scroll Set up
shot a-0-off
tap Set up
see Let agents on “Desk PC” ask for logins?
shot a-1-allow
tap =Allow
scroll Remove
shot a-2-on
wait 4
home"

  on $phone shell "input keyevent SLEEP; sleep 1; am kill $APP"
  asks https://www.harbour.example.com & asking=$!
  that 'T was closed and the screen off: a notification' noticed
  phone_does 'Android ended T before you tap: the question is still there, with the one login for this site' "shell input keyevent WAKEUP
shell wm dismiss-keyguard
${passwords/home/asked}
see Your passwords are locked
type 0=$MASTER
tap =Open
see harbour.example.com
see Harbour Library
see The PC gets the username and password of “Harbour Library”.
never This login is not saved for
shot a-3-approve
type 0=not this one either
tap Approve
see That was not right, so nothing was sent
type 0=$MASTER
tap Approve
see Sent. The program types it into harbour.example.com.
shot a-4-sent"
  wait $asking
  that 'the program has it' grep -q '"username":"ana.harbour@example.com","password":"Kite-Lantern-1"' $OUT/agent-answer.txt
  rm $OUT/agent-answer.txt

  on $phone shell rm -f /sdcard/pc-ask; at ask asks https://bank.example.org & asking=$!
  phone_does 'for a site without a login you see the list, and you refuse' "$asked
see bank.example.org
see Left out: 1 login marked “Never send to a PC”
see Harbour Library
shot a-5-other-site
tap Harbour Library
see This login is not saved for bank.example.org.
scroll Refuse
tap Refuse
see Refused. The agent gets nothing.
home
shade
gone Claude asks for a login
back"
  wait $asking
  that 'the agent hears that you refused' grep -q 'The owner refused' $OUT/agent-answer.txt

  # The same signed question twice, as somebody who took over the service could send it. The first is answered: an open one may show again.
  repeated() { node --input-type=module -e "import { ask } from './$agent'; import { writeFileSync } from 'node:fs'; const real = fetch
    globalThis.fetch = (url, options) => { if (String(url).endsWith('/ask_login')) writeFileSync('$OUT/agent-question.json', options.body); return real(url, options) }
    try { await ask({ site: 'https://again.example.org' }, 'Claude') } catch (e) { console.log(e.message) }; process.exit(0)" > $OUT/agent-answer.txt 2>&1; }
  on $phone shell rm -f /sdcard/pc-ask; at ask repeated & asking=$!
  phone_does 'a question comes once' "$asked
see again.example.org
tap Refuse
see Refused. The agent gets nothing.
home"
  wait $asking
  on $phone shell dumpsys notification --noredact | grep -q "Claude asks for a login" && echo "note: it was there before the repeat"
  echo "repeat: $(curl -s -m 20 -w ' %{http_code}' -H 'authorization: Bearer code' -d @$OUT/agent-question.json localhost:8788/ask_login)"; sleep 5
  that '... and not again when somebody repeats it' eval '! on $phone shell dumpsys notification --noredact | grep -q "Claude asks for a login"'

  on $phone shell rm -f /sdcard/pc-ask; at ask node $agent secret 'Harbour Library' 'Test the forecast' > $OUT/agent-secret.txt 2>&1 & asking=$!
  phone_does 'a secret without a website, by its name' "${asked/asks for a login/asks for “Harbour Library”}
see What for: Test the forecast
see It is saved in a file on the PC
shot a-6-secret
type 0=$MASTER
tap Approve
see Sent. The program saves it in a file on the PC."
  wait $asking
  that 'it is in the file' grep -qx 'Kite-Lantern-1' "$(sed -n 's/^password: //p' $OUT/agent-secret.txt)"
  that '... and not in what the agent reads' eval '! grep -q "Kite-Lantern-1\|ana.harbour" $OUT/agent-secret.txt'
  node $agent delete > /dev/null
  that '... and deleted' eval '[ -z "$(ls -A $OUT/secrets)" ]'

  node $agent open http://localhost:8791/ > /dev/null 2>&1
  on $phone shell rm -f /sdcard/pc-ask; at ask node $agent login > $OUT/agent-login.txt 2>&1 & browser=$!
  phone_does 'the whole way, with a page in Chrome' "$asked
see localhost:8791
tap Harbour Library
type 0=$MASTER
tap Approve
see Sent."
  wait $browser
  that 'it is typed into the page' grep -q 'Typed: username and password' $OUT/agent-login.txt
  node $agent read > $OUT/agent-read.txt
  that '... which got both' grep -q 'page has 23 and 14' $OUT/agent-read.txt
  that '... and the agent never saw them' eval '! grep -qiE "$SECRETS" $OUT/agent-login.txt $OUT/agent-read.txt $OUT/agent-service.log'
  node $agent close > /dev/null

  cp $OUT/agent-key.pem $OUT/agent-key-first.pem; rm $OUT/agent-key.pem
  node $agent pair > /dev/null 2>&1; node $agent close > /dev/null
  # The service takes it, but T does not know who signed it.
  timeout 12 node --input-type=module -e "import { ask } from './$agent'; await ask({ site: 'https://harbour.example.com' }, 'Claude')" > $OUT/agent-other.txt 2>&1
  that 'another PC with the key of the service cannot ask' eval 'grep -q "Asked on the phone" $OUT/agent-other.txt && ! on $phone shell dumpsys notification --noredact | grep -q "Claude asks for a login"'
  mv $OUT/agent-key-first.pem $OUT/agent-key.pem

  phone_does 'you remove the PC in the settings' "$unlocked
tap [Password settings]
scroll Remove
tap Remove
see =Off
wait 4"
  asks https://harbour.example.com
  that 'and nobody is asked any more' grep -q 'No phone could be asked' $OUT/agent-answer.txt
  kill $service $site 2> /dev/null
  tablet=$phone
  that 'T left nothing in the cloud, the logs, the notifications or its readable files' nothing_leaked
  tablet=5556
}

for part in ${@:-page phone versions agents}; do "test_$part"; done
[ -z "${SHOTS:-}" ] || for shot in $(on $phone shell "ls /sdcard/Android/data/$APP/files" 2> /dev/null | tr -d '\r' | grep '^[ta]-.*png$'); do
  on $phone exec-out cat "/sdcard/Android/data/$APP/files/$shot" > "$SHOTS/$shot"
done
exit $failed
