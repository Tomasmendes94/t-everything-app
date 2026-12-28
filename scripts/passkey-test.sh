#!/usr/bin/env bash
# Passkeys: does T make and use one for the right site or app, on both devices, and for nobody else? On emulators, with made-up accounts only. Everything
# that T answers is checked by @simplewebauthn/server in testing/passkeys/server.mjs.
#
# Before it: as for sync-test.sh, and wait until the Firebase emulators listen. The phone (port 5554) and the tablet (TABLET, 5560) both need Android 14 or
# later with a Chrome. In a folder outside this repo whose path is in T_PASSKEY_TOOLS: `npm i @simplewebauthn/server`. It needs openssl and JAVA_HOME (17).
#
# `scripts/passkey-test.sh` tests everything; `scripts/passkey-test.sh apps` only that part. SHOTS=<folder> makes pictures there.
# Now and then Chrome gives the test tool an empty page: `see Made for` or `see Welcome` then fails, while build/passkeys/server.log and the picture have it.
# Repeat that part.
cd "$(dirname "$0")/.."
# The functions of the other test, without running it.
source <(sed -e '/^on \$tablet shell .wm size 1600/,$d' -e "s|^cd .*|cd '$PWD'|" scripts/sync-test.sh)
tablet=${TABLET:-5560}
OUT=build/passkeys JETTY=com.example.jetty
SERVICE=$APP/io.github.tomasmendes94.everything.feature.passwords.passkeys.TCredentialService
ANA=ana.harbour@example.com BEN=ben.harbour@example.com CLEO=cleo.harbour@example.com
mkdir -p $OUT ${SHOTS:-}
: "${T_PASSKEY_TOOLS:?}"

phone_does() { that "$1" play $phone <<< "$2"; }
tablet_does() { that "$1" play $tablet <<< "$2"; }

unlock="see Your passwords are locked
type 0=$MASTER
tap =Open"
# T itself. A test starts T anew each time, so it starts locked.
passwords="shell am start -a android.intent.action.VIEW -n $APP/io.github.tomasmendes94.everything.MainActivity --es shortcut_route passwords/home"
unlocked="$passwords
$unlock
see ~Search.*|No logins yet"
signed_in='open
tap Sign in with Google
see Meals today
scroll Audiobooks
wait 2'
# page [ana|ben|cleo]: the site, in Chrome
page() { echo "shell am start -a android.intent.action.VIEW -d http://localhost:8791/?who=${1:-ana}&at=$RANDOM com.android.chrome
wait 3
see Ready"; }
# app <create|get> <site> [more]: the test app asks
app() { echo "shell am start -S -n ${APP_ID:-$JETTY}/$JETTY.Ask --es do $1 --es rp $2 ${3:-}"; }

prepare_sites() {
  # Twice: a virus scanner can hold a file of it for a moment.
  testing/passkeys/build.sh > /dev/null 2>&1 || testing/passkeys/build.sh > /dev/null || exit 1
  [ -f $OUT/key.pem ] || openssl req -x509 -newkey rsa:2048 -nodes -keyout $OUT/key.pem -out $OUT/cert.pem -days 3000 -subj '/CN=T test pages' \
    -addext 'subjectAltName=DNS:*.example.com' > /dev/null 2>&1
  node testing/passkeys/server.mjs "$T_PASSKEY_TOOLS" $OUT/key.pem $OUT/cert.pem "$(cat $OUT/app/certificate.txt)" > $OUT/server.log 2>&1 &
  server=$!
  trap 'kill $server' EXIT
  for _ in $(seq 40); do grep -q ready $OUT/server.log && break; sleep 0.25; done
  grep -q ready $OUT/server.log || { cat $OUT/server.log; exit 1; }
}

# device <port>: T gives the passkeys on it, and Chrome and the test app find the site
device() {
  prepare $1
  on $1 shell "settings put secure credential_service $SERVICE; settings put secure credential_service_primary $SERVICE; settings put secure autofill_service null
    setprop debug.t.screenshots $([ -n "${SHOTS:-}" ] && echo 1 || echo 0); logcat -G 16M; logcat -c; rm -f /sdcard/Download/*.kdbx; settings put global stay_on_while_plugged_in 3
    settings put system accelerometer_rotation 0; settings put system user_rotation 0; input keyevent WAKEUP; wm dismiss-keyguard
    pm uninstall $JETTY; pm uninstall org.mozilla.firefox; pm clear com.android.chrome; am set-debug-app --persistent com.android.chrome
    echo 'chrome --disable-fre --no-first-run --no-default-browser-check' > /data/local/tmp/chrome-command-line
    chmod 644 /data/local/tmp/chrome-command-line; pm grant com.android.chrome android.permission.POST_NOTIFICATIONS" > /dev/null 2>&1
  on $1 install $OUT/app/jetty.apk > /dev/null
  on $1 reverse tcp:8791 tcp:8791 > /dev/null
}

approve="type 0=$MASTER
tap =Approve"
# In Android's own list
make="tap =Make a passkey
tap Continue"
use="tap =Sign in
see Use your saved passkey
tap Continue
see Sign in with a passkey"
unlock_in_list="see Unlock sign-in options
tap Unlock T
$unlock"
screen_off='shell input keyevent SLEEP
wait 2
shell input keyevent WAKEUP
wait 1
shell wm dismiss-keyguard
wait 1'

vault() {
  phone_does 'a vault on the phone' "$signed_in
tap Not set up yet
$make_vault
wait 2"
}
first_passkey() {
  phone_does 'a passkey made in Chrome: the site is satisfied with it' "$unlocked
$(page)
$make
see New passkey
see =localhost
see =$ANA
see T makes a new login
wait 1
shot make
$approve
see Made for $ANA
wait 3"
}

test_chrome() {
  on $phone shell settings put secure credential_service "''" < /dev/null; on $phone shell settings put secure credential_service_primary "''" < /dev/null
  phone_does 'the settings say when Android does not ask T for passkeys' "$unlocked
tap [Password settings]
scroll Passkeys
scroll Not switched on in Android
see Not switched on in Android
shot settings-off"
  on $phone shell "settings put secure credential_service $SERVICE; settings put secure credential_service_primary $SERVICE" < /dev/null
  phone_does 'and when it does' "$unlocked
tap [Password settings]
scroll T makes and keeps passkeys
scroll For sites in browsers
see T makes and keeps passkeys
never Not switched on in Android
shot settings-on"
  phone_does 'cancelled, and gone back: the site gets an error, and T has nothing' "$unlocked
$(page)
$make
see New passkey
tap =Cancel
see Error: NotAllowedError
$make
see New passkey
wait 1
back
see Error: NotAllowedError
$passwords
see No logins yet"
  phone_does 'another password than the master password makes nothing' "$unlocked
$(page)
$make
see New passkey
type 0=not this one either
tap =Approve
see That was not right, so nothing was made
wait 1
shot make-wrong
tap =Cancel
see Error: NotAllowedError
$passwords
see No logins yet"
  # A folder where T writes the new vault first
  on $phone shell "mkdir -p /data/data/$APP/no_backup/vault.json.new/x" < /dev/null
  phone_does 'the vault cannot be written: the site gets an error, and T has no half passkey' "$unlocked
$(page)
$make
see New passkey
$approve
see ~.*not saved.*|.*could not.*
never Made for
wait 1
shot make-not-saved
tap =Cancel
see Error:
$passwords
see No logins yet"
  on $phone shell "rm -r /data/data/$APP/no_backup/vault.json.new" < /dev/null
  first_passkey
  phone_does 'it is in a new login' "$unlocked
tap =localhost
see $ANA
scroll Passkey
see Passkey
wait 1
shot login"
  phone_does 'it signs in, after the master password' "$unlocked
$(page)
tap =Sign in
see Use your saved passkey
wait 1
shot list
tap Continue
see Sign in with a passkey
see =localhost
see =$ANA
wait 1
shot use
$approve
see Welcome $ANA"
  phone_does 'not with another password, and not when you cancel' "$unlocked
$(page)
$use
type 0=not this one either
tap =Approve
see That was not right
never Welcome
wait 1
shot use-wrong
tap =Cancel
see Error: NotAllowedError
never Welcome"
  phone_does 'also when the site asks for the passkeys of this user' "$unlocked
$(page)
tap =Sign in as this user
see Use your saved passkey
tap Continue
$approve
see Welcome $ANA"
  phone_does 'locked: first T is opened, then you choose the passkey, and then you approve it' "$(page)
tap =Sign in
see Unlock sign-in options
never $ANA
shot list-locked
tap Unlock T
$unlock
see Use your saved passkey
tap Continue
see Sign in with a passkey
never Welcome
$approve
see Welcome $ANA"
  phone_does 'locked, and T has none that fits: it says so' "$(page)
tap =Sign in with a lost one
$unlock_in_list
see T has no passkey for localhost
wait 1
shot none
tap =Close
wait 2
never $ANA"
  phone_does 'open, and T has none that fits: it is not in the list' "$unlocked
$(page)
tap =Sign in with a lost one
wait 5
never $ANA
never Unlock T"
  phone_does 'the site does not want a second one for this account' "$unlocked
$(page)
tap =Make another one
tap Continue
see T already has a passkey for this account
wait 1
shot excluded
tap =OK
see Error: InvalidStateError"
  phone_does 'T does not offer to make a kind of passkey that it cannot make' "$unlocked
$(page)
tap =Make an RSA one
wait 5
never New passkey
never Your passwords in T"
  phone_does 'turned while you approve: it still signs in' "$unlocked
$(page)
$use
type 0=$MASTER
shell settings put system user_rotation 1
wait 3
see Sign in with a passkey
scroll =Approve
shot turned
tap =Approve
shell settings put system user_rotation 0
see Welcome $ANA"
  phone_does 'turned while it makes one: the site hears of it once, and T has it' "$unlocked
$(page ben)
$make
see Keep it in
type 0=$MASTER
tap =Approve
shell settings put system user_rotation 1
wait 2
shell settings put system user_rotation 0
see Made for $BEN
wait 2"
  phone_does 'locked while it asks to sign in: it has to be unlocked and approved again' "$unlocked
$(page)
tap =Sign in as this user
see Use your saved passkey
tap Continue
see Sign in with a passkey
type 0=$MASTER
$screen_off
see Your passwords are locked
never Welcome
$unlock
see Sign in with a passkey
$approve
see Welcome"
  phone_does 'locked while it asks to make one: nothing is made' "$unlocked
$(page cleo)
$make
see New passkey
see Keep it in
$screen_off
see Your passwords are locked
never Made for
tap [Back]
wait 3"
  # After the screen was off, Chrome sometimes gives the test an empty page.
  that '... and the site gets an error' eval 'tail -1 $OUT/server.log | grep -q "shows Error: NotAllowedError"'
  phone_does 'made while T is locked: unlocked and approved' "$(page cleo)
$make
$unlock
see New passkey
see Keep it in
wait 1
shot make-where
$approve
see Made for $CLEO
wait 2"
}

# Which login a passkey goes in
test_place() {
  local login="tap [New login]
type 0=Harbour Office
type 1=$BEN
type 2=Kite-Lantern-1
type 3=http://localhost
scroll =Save
tap =Save"
  first_passkey
  phone_does 'a login with the same username: the passkey goes in there' "$unlocked
$login
see Harbour Office
wait 2
$(page ben)
$make
see T keeps the passkey in your login “Harbour Office”
wait 1
shot make-home
$approve
see Made for $BEN
wait 2
$passwords
tap Harbour Office
scroll Passkey
see Passkey"
  phone_does 'another username: you can choose the login' "$unlocked
$(page cleo)
$make
see Keep it in localhost
tap Keep it in Harbour Office
$approve
see Made for $CLEO
wait 2
$passwords
tap Harbour Office
scroll *$CLEO
see *$CLEO"
  phone_does 'more than one: you choose the account' "$unlocked
$(page)
tap =Sign in
see Choose a saved
wait 1
shot list-more
tap *$CLEO
wait 1
maybe Continue
see Sign in with a passkey
see =$CLEO
$approve
see Welcome $CLEO"
}

# The site that an app asks for says which apps are its own. T believes only port 443 and a certificate that Android trusts, so for this part the phone finds
# the sites at its own address, and trusts the certificate of the test pages. Both are gone again afterwards.
trust_sites() {
  store=/data/local/tmp/t-store name=$(openssl x509 -subject_hash_old -noout -in $OUT/cert.pem) trusted=/apex/com.android.conscrypt/cacerts
  on $phone reverse tcp:443 tcp:8443 > /dev/null
  on $phone push $OUT/cert.pem /data/local/tmp/$name.0 > /dev/null 2>&1
  on $phone shell "rm -rf $store; mkdir $store; cp $trusted/* $store; mv /data/local/tmp/$name.0 $store; chmod 755 $store; chmod 644 $store/*
    { cat /system/etc/hosts; echo; echo 127.0.0.1 pier.example.com buoy.example.com quay.example.com; } > /data/local/tmp/t-hosts; chmod 644 /data/local/tmp/t-hosts
    chcon -R u:object_r:system_security_cacerts_file:s0 $store; chcon u:object_r:system_file:s0 /data/local/tmp/t-hosts
    nsenter -t 1 -m -- mount --bind /data/local/tmp/t-hosts /system/etc/hosts
    for z in \$(pidof zygote64 zygote); do nsenter -t \$z -m -- mount --bind $store $trusted; done" < /dev/null
}
distrust_sites() {
  on $phone shell "nsenter -t 1 -m -- umount /system/etc/hosts
    for z in \$(pidof zygote64 zygote); do nsenter -t \$z -m -- umount $trusted; done; rm -rf $store /data/local/tmp/t-hosts" < /dev/null
  on $phone reverse --remove tcp:443 > /dev/null 2>&1
}
swap() { on $phone uninstall $JETTY > /dev/null; on $phone install $OUT/app/$1.apk > /dev/null; }

# nothing_for <what> <site> [more for the app] [start]: Android shows its list, or an error, once T has answered, and T is not in it. Android's list stays open
# over everything, so each request closes it, also one that a failed check left. The site must have been asked, or not (ASKED=0), so that this is not about another request.
nothing_for() {
  local before; before=$(grep -c "Asked: $2/" $OUT/server.log)
  close() { on $phone shell "input keyevent BACK; sleep 1; input keyevent BACK; sleep 1; input keyevent HOME" < /dev/null; }
  close
  phone_does "$1: no passkey" "${4:-$unlocked}
$(app get $2 "${3:-}")
see ~Sign in another way|Error: .*NO_CREDENTIAL
never ~Unlock T|T could not .*|.*harbour.*|Use your saved .*|T
back"
  close
  phone_does '... and none is made' "${4:-$unlocked}
$(app create $2 "${3:-}")
see ~Create passkey on another device.*|Error: .*NO_CREATE_OPTIONS
never =T
never ~Your passwords in T|New passkey|Save another way
back"
  that "... and the site was asked ${ASKED:-2} times" [ $(($(grep -c "Asked: $2/" $OUT/server.log) - before)) = ${ASKED:-2} ]
}

test_apps() {
  trust_sites
  phone_does 'a null in what the app asks is nothing, and not the word' "$unlocked
$(app create pier.example.com '--es kind null')
tap Continue
see New passkey
see $ANA
never null
tap =Cancel
see Error"
  phone_does 'an app that the site names makes a passkey' "$unlocked
$(app create pier.example.com)
tap Continue
see New passkey
see =pier.example.com
see In the app Jetty ($JETTY)
wait 1
shot app-make
$approve
see Made for $ANA
wait 2"
  phone_does 'and signs in with it' "$unlocked
$(app get pier.example.com)
see Use your saved passkey
tap Continue
see In the app Jetty ($JETTY)
wait 1
shot app-use
$approve
see Welcome $ANA"
  phone_does 'a hash that an app made itself is not signed: T signs for the app' "$unlocked
$(app get pier.example.com '--ez hash true')
tap Continue
$approve
see Welcome $ANA"
  nothing_for 'a site that names another app' buoy.example.com
  nothing_for 'a site that names no app' quay.example.com
  ASKED=0 nothing_for 'the site of the browser' localhost
  ASKED=0 nothing_for 'an app that says it speaks for a site' pier.example.com '--es origin https://pier.example.com'
  nothing_for 'locked: T does not even ask to be unlocked' buoy.example.com '' home
  swap jetty-other-key
  nothing_for 'the same app signed by somebody else' pier.example.com
  swap jetty
  on $phone install $OUT/app/firefox.apk > /dev/null
  APP_ID=org.mozilla.firefox ASKED=0 nothing_for 'an app that calls itself Firefox' pier.example.com '--es origin https://pier.example.com'
  on $phone uninstall org.mozilla.firefox > /dev/null
  # The site itself gives no answer. The test app still reaches its server.
  on $phone reverse --remove tcp:443
  phone_does 'the site cannot be asked: T says so, and gives nothing' "$unlocked
$(app get pier.example.com)
see T could not check this app
never $ANA
shot app-unknown-list
tap T could not check this app
see T could not ask pier.example.com whether this app is its own
never $ANA
wait 1
shot app-unknown
tap =Cancel
see T could not check this app
back
see Error
$(app create pier.example.com)
tap Continue
see T could not ask pier.example.com whether this app is its own
never Approve
tap =Cancel
see Error"
  distrust_sites
}

test_tablet() {
  first_passkey
  device $tablet
  that 'the tablet opens the vault' play $tablet <<< "$signed_in
tap Locked
$unlock
see =localhost"
  tablet_does 'the passkey of the phone signs in on the tablet' "$unlocked
$(page)
$use
wait 1
shot tablet-use
$approve
see Welcome $ANA"
  tablet_does 'also from a locked vault' "$(page)
tap =Sign in
$unlock_in_list
see Use your saved passkey
tap Continue
$approve
see Welcome $ANA"
  tablet_does 'one made on the tablet' "$unlocked
$(page ben)
$make
see Keep it in
$approve
see Made for $BEN"
  # At once after it: T on the phone has not heard of it yet.
  phone_does '... is in the list of the phone' "$unlocked
$(page)
tap =Sign in
see Choose a saved
see *$BEN"
  tablet_does 'without a connection it signs in with what it has' "$unlocked
shell cmd connectivity airplane-mode enable
wait 3
$(page)
tap =Sign in
see Choose a saved
tap *$ANA
wait 1
maybe Continue
$approve
see Welcome $ANA
shell cmd connectivity airplane-mode disable"
  on $tablet shell cmd connectivity airplane-mode disable < /dev/null
}

test_backup() {
  first_passkey
  phone_does 'a backup with the passkey in it' "$unlocked
tap [Password settings]
scroll Import
tap =Make
type 0=$MASTER
tap Choose a place
tap ~(?i)save
see The backup is written, and T read it back: 1 login.
wait 3"
  on $phone shell pm clear $APP > /dev/null; forget_cloud
  vault
  phone_does 'everything is gone: the site gets nothing from T' "$unlocked
$(page)
tap =Sign in
wait 5
never $ANA"
  phone_does 'the backup is read back' "$unlocked
tap Import a file
tap Choose a file
tap T passwords
type 0=$MASTER
tap Open the file
tap Import 1 new login
see Added
wait 3"
  phone_does 'and the passkey signs in again' "$unlocked
$(page)
$use
$approve
see Welcome $ANA"
}

# What was typed, made and signed is in no log, notification or list of screens, and the cloud cannot read it. The name of a site is in Chrome's own logs and
# in those of Android, so that only counts for T.
nothing_left_behind() {
  local all=$OUT/left found=0 uid tools=' (UiObject2|UiDevice|BySelector|ByMatcher|TestRunner|QueryController|InteractionController|Until|WaitMixin|UiAutomation[A-Za-z]*) *: '
  uid=$(on $phone shell pm list packages -U $APP | tr -d '\r' | grep "^package:$APP " | sed 's/.*uid://')
  on $phone shell logcat -d -b all | grep -vE "$tools" > $all-log
  on $phone shell logcat -d -b all --uid=$uid | grep -vE "$tools" > $all-own-log
  on $phone shell dumpsys notification --noredact > $all-notifications
  on $phone shell "dumpsys activity activities; dumpsys activity recents; dumpsys credential" > $all-activities
  on $phone shell "cat /dev/null \$(find /data/data/$APP -type f) | strings" > $all-own-files
  curl -s -m 15 -H 'authorization: Bearer owner' "http://localhost:8080/v1/projects/demo-t/databases/(default)/documents/modules/passwords/versions?pageSize=300" > $all-cloud
  [ -s $all-own-log ] && [ -s $all-own-files ] && grep -q '"record"' $all-cloud || { echo '  nothing to look at'; return 1; }
  for file in $all-*; do
    grep -iE "@example|of the harbour|correct horse" $file | head -3 | cut -c1-200 | sed "s|^|  $file: |" | grep . && found=1
  done
  for file in $all-own-* $all-notifications; do
    grep -iE "[a-z0-9]+\.example\.com|localhost:8791" $file | head -3 | cut -c1-200 | sed "s|^|  $file: |" | grep . && found=1
  done
  return $found
}

prepare_sites
for part in ${@:-chrome place apps tablet backup}; do
  # The tablet too, or it would put its vault back in the cloud.
  on $tablet shell pm clear $APP > /dev/null 2>&1
  forget_cloud
  device $phone
  vault
  "test_$part"
  that 'nothing of all this in the logs, the notifications, the list of screens, the readable files of T or the cloud' nothing_left_behind
  [ -z "${SHOTS:-}" ] || for port in $phone $tablet; do on $port pull /sdcard/Android/data/$APP/files/. $SHOTS > /dev/null 2>&1; done
  rm -f ${SHOTS:-build}/code.txt ${SHOTS:-build}/failed.png
done
# Otherwise the next test can find this app in front.
on $phone uninstall $JETTY > /dev/null
exit $failed
