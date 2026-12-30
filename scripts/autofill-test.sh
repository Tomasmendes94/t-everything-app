#!/usr/bin/env bash
# Does T fill in the right login in the right app and site, and nothing anywhere else? On emulators, with made-up logins only.
#
# Before it: as for sync-test.sh, and wait until the Firebase emulators listen. The phone needs a Chrome of version 135 or newer (the image of
# Android 37.2 has one), the tablet is any other emulator, only for `devices`. SCREENSHOTS=1 puts pictures in build/autofill/shots. PHONE=5558 and TABLET=5556 are their ports. It needs openssl and JAVA_HOME (17).
#
# `scripts/autofill-test.sh` tests everything; `scripts/autofill-test.sh apps` only that part: vouch, apps, saves, fakes, chrome, quiet, devices.
cd "$(dirname "$0")/.."
# The functions of the other test, without running it.
source <(sed -e '/^on \$tablet shell .wm size 1600/,$d' -e "s|^cd .*|cd '$PWD'|" scripts/sync-test.sh)
phone=${PHONE:-5558} tablet=${TABLET:-5556}
OUT=build/autofill SHOP=com.example.quay
SERVICE=$APP/io.github.tomasmendes94.everything.feature.passwords.autofill.TAutofillService
mkdir -p $OUT/shots

# phone_does <what> <steps>
phone_does() { that "$1" play $phone <<< "$2"; }

unlock="see Your passwords are locked
type 0=$MASTER
tap =Open"
# T itself, with the vault open. A test starts T anew each time, so it starts locked.
passwords="shell am start -a android.intent.action.VIEW -n $APP/io.github.tomasmendes94.everything.MainActivity --es shortcut_route passwords/home"
unlocked="$passwords
$unlock
see Search"
# form <name> [claimed site]
form() { echo "shell am start -S -n $1 --es form $2${3:+ --es site $3}
see Form $2"; }
login="$(form $SHOP/.Forms login)
tap ?Username"
ANA=ana.harbour@example.com BEN=ben.harbour@example.com

vault_with_a_login() {
  "$OUT/../../testing/shop/build.sh" > /dev/null || exit 1
  prepare $phone; forget_cloud
  on $phone shell "pm uninstall $SHOP; pm uninstall org.mozilla.firefox" > /dev/null 2>&1
  on $phone install -r $OUT/shop/quay.apk > /dev/null
  on $phone shell "settings put secure autofill_service $SERVICE; setprop debug.t.screenshots ${SCREENSHOTS:-0}; logcat -G 16M; logcat -c"
  phone_does 'a vault with a login for harbour.example.com' "open
tap Sign in with Google
see Fitness
scroll Audiobooks
wait 2
tap Not set up yet
$make_vault
tap [New login]
type 0=Harbour Library
type 1=$ANA
type 2=Kite-Lantern-1
type 3=harbour.example.com
scroll =Save
tap =Save
see Harbour Library
wait 3"
}

test_apps() {
  phone_does 'an app that says it is harbour.example.com is not offered that login' "$unlocked
$(form $SHOP/.Forms web https://harbour.example.com:8443)
tap ?Username
see Choose a login
never $ANA
tap Choose a login
see On a web page inside this app. The app says that it is harbour.example.com
tap Harbour Library
see This login is for harbour.example.com
never Remember
shot claims"
  phone_does 'locked, an app that T does not know: you choose, and T asks if you are sure' "$login
tap Unlock T
shot app-unlock
$unlock
see Choose a login
see App · $SHOP
shot app-choose
tap Harbour Library
see This login is for harbour.example.com
see You are in the app Quay
shot app-sure
scroll Fill in
wait 1
tap Fill in
see =$ANA
tap Log in
see In: $ANA / Kite-Lantern-1"
  phone_does 'it did not remember that by itself; now you ask it to' "$login
tap Unlock T
$unlock
tap Harbour Library
tap Remember for next time
scroll Fill in
wait 1
tap Fill in
see =$ANA
wait 3"
  phone_does 'locked, one login fits: it is filled in at once' "$login
tap Unlock T
$unlock
see =$ANA
tap Log in
see In: $ANA / Kite-Lantern-1"
  phone_does 'open: the login is offered in the field' "$unlocked
$login
see $ANA
see Choose a login
shot app-offer
tap $ANA
wait 2
tap Log in
see In: $ANA / Kite-Lantern-1"
  phone_does 'another login, typed by hand: Android asks, and T saves it' "$login
type 0=$BEN
type 1=Never-Saved-2
tap Log in
wait 3
shot save-android
tap ~(?i)save
$unlock
see Save this login?
see =Quay
wait 1
shot save
tap =Save
see In: $BEN
wait 3"
  phone_does 'two logins fit: both are offered, and the second one is filled in' "$unlocked
$login
see $ANA
see $BEN
shot app-two
tap $BEN
wait 2
tap Log in
see In: $BEN / Never-Saved-2"
  phone_does 'locked, two logins fit: you choose, without a question' "$login
tap Unlock T
$unlock
see For Quay
tap *$BEN
wait 2
tap Log in
see In: $BEN / Never-Saved-2"
  phone_does 'another password for the same username: T changes that login and keeps the old password' "$login
type 0=$BEN
type 1=Kite-Lantern-3
tap Log in
tap ~(?i)save|update
$unlock
see T keeps the password that this one replaces
shot update
tap =Save
see In: $BEN
wait 3
$passwords
see Search
tap *$BEN
tap [Show password]
see Kite-Lantern-3
tap [Show old password]
see Never-Saved-2"
  phone_does 'what T has already is not asked again' "$unlocked
$login
tap $ANA
wait 2
tap Log in
see In: $ANA
never ~(?i)save"
  phone_does 'the username on one page and the password on the next' "$unlocked
$(form $SHOP/.Forms pages)
tap ?Username
tap $ANA
wait 2
tap Next
see Hello $ANA
tap ?Password
tap $ANA
wait 2
tap Log in
see In: $ANA / Kite-Lantern-1"
  phone_does 'a new login in two pages is saved with its username' "$unlocked
$(form $SHOP/.Forms pages)
tap ?Username
wait 2
type 0=eva.harbour@example.com
back
tap Next
see Hello
tap ?Password
wait 2
type 0=Kite-Lantern-4
back
tap Log in
tap ~(?i)save
see Save this login?
see eva.harbour@example.com
tap =Save
see In: eva
wait 3"
  phone_does 'a sign-up: T makes a password and keeps it' "$unlocked
$(form $SHOP/.Forms signup)
tap ?Choose a password
tap New strong password
see Make a new login
type 0=new.harbour@example.com
wait 1
shot new-password
scroll Use this password
tap Use this password
wait 2
tap Join
see In: new.harbour@example.com / 
$passwords
see Search
see *new.harbour@example.com"
  phone_does 'a changed password: the old and the new one are filled in together' "$unlocked
$(form $SHOP/.Forms change)
tap ?New password
tap New strong password
tap Change Harbour Library
scroll Use this password
tap Use this password
wait 2
tap =Change
see In: Kite-Lantern-1 / 
wait 3"
  phone_does 'nothing in a field for a code' "$unlocked
$(form $SHOP/.Forms code)
tap ?Verification
never Choose a login"
  phone_does 'the right app, with a page of another site in it: no offer' "$unlocked
$(form $SHOP/.Forms web https://evil.example.com)
tap ?Username
see Choose a login
never $ANA
tap Choose a login
see On a web page inside this app. The app says that it is evil.example.com"
}

# How the phone is held: 0 upright, 1 on its side.
turn() { echo "shell settings put system accelerometer_rotation 0
shell settings put system user_rotation $1"; }

test_saves() {
  phone_does 'the login is remembered for the app' "$login
tap Unlock T
$unlock
tap Harbour Library
tap Remember for next time
scroll Fill in
wait 1
tap Fill in
see =$ANA
wait 3"
  phone_does 'a login without a password: T says that there is nothing to fill in' "$unlocked
tap [New login]
type 0=Harbour Empty
type 1=empty.harbour@example.com
scroll =Save
tap =Save
see Harbour Empty
$(form $SHOP/.Forms pages)
tap ?Username
wait 2
type 0=x
back
tap Next
see Hello
tap ?Password
tap ~(Choose a login|Unlock T)
scroll Harbour Empty
tap Harbour Empty
see “Harbour Empty” has no password
wait 1
shot nothing-to-fill"
  phone_does 'a password without a username: T says whose password it would replace, and another account becomes a new login' "$login
wait 2
back
type 1=Never-Saved-5
tap Log in
tap ~(?i)save
$unlock
see T could not see which username you typed
see This becomes the password of $ANA
never Username
shot save-whose
tap Make a new login
see Username
type 0=$BEN
wait 1
shot save-other
tap =Save
see In:
wait 3
$passwords
see Search
see *$BEN
tap Harbour Library
see $ANA
tap [Show password]
see Kite-Lantern-1"
  phone_does 'the phone is turned while you save: it is saved once, and T goes away' "$login
type 0=eva.harbour@example.com
type 1=Never-Saved-6
tap Log in
tap ~(?i)save
$unlock
see Save this login?
$(turn 1)
wait 3
scroll =Save
tap =Save
$(turn 0)
see In: eva
wait 3
$passwords
see Search
once *eva.harbour@example.com"
  phone_does 'the phone is turned while T makes a password: the fields get the one that T kept' "$unlocked
$(form $SHOP/.Forms signup)
tap ?Choose a password
tap New strong password
see Make a new login
type 0=new.harbour@example.com
$(turn 1)
wait 3
scroll Use this password
tap Use this password
$(turn 0)
wait 4
see =new.harbour@example.com
tap Join
see In: new.harbour@example.com /
$passwords
see Search
once *new.harbour@example.com"
  phone_does 'the phone is turned while you choose, with something to remember' "$login
tap Unlock T
$unlock
see =Choose a login
scroll Harbour Empty
tap Harbour Empty
see Is this right?
tap Remember for next time
$(turn 1)
wait 3
scroll Fill in
wait 1
tap Fill in
$(turn 0)
see =empty.harbour@example.com
wait 3
$passwords
see Search
tap Harbour Empty
see com.example.quay"
  on $phone shell 'settings put system user_rotation 0; settings put system accelerometer_rotation 1'
}

test_fakes() {
  phone_does 'the login is remembered for the app' "$login
tap Unlock T
$unlock
tap Harbour Library
tap Remember for next time
scroll Fill in
wait 1
tap Fill in
see =$ANA
wait 3"
  on $phone uninstall $SHOP > /dev/null; on $phone install $OUT/shop/quay-other-key.apk > /dev/null
  phone_does 'the same app signed by somebody else gets no offer, only a warning' "$unlocked
$login
see Choose a login
never $ANA
tap Choose a login
see This may be a fake
wait 1
shot fake"
  on $phone uninstall $SHOP > /dev/null; on $phone install $OUT/shop/quay.apk > /dev/null
  on $phone install $OUT/shop/firefox.apk > /dev/null
  phone_does 'an app that calls itself Firefox gets nothing at all' "$unlocked
$(form org.mozilla.firefox/$SHOP.Forms web https://harbour.example.com)
tap ?Username
never Choose a login
never $ANA"
  on $phone uninstall org.mozilla.firefox > /dev/null
}

# Chrome on this device: every *.example.com is the PC, and its certificate is good enough.
prepare_pages() {
  [ -z "${pages:-}" ] || return 0
  [ -f $OUT/key.pem ] || openssl req -x509 -newkey rsa:2048 -nodes -keyout $OUT/key.pem -out $OUT/cert.pem -days 3000 -subj '/CN=T test pages' \
    -addext 'subjectAltName=DNS:*.example.com' > /dev/null 2>&1
  node testing/pages/server.mjs $OUT/key.pem $OUT/cert.pem "$(cat $OUT/shop/certificate.txt)" > $OUT/pages.log 2>&1 &
  pages=$!
  trap 'kill $pages' EXIT
  on $phone reverse tcp:8443 tcp:8443 > /dev/null; on $phone reverse tcp:8081 tcp:8081 > /dev/null
}

# Chrome only tells Android about what is typed with a keyboard. by_hand <field> <text>
by_hand() { echo "tap ?$1
wait 2
shell input text $2
wait 1"; }

# page <path> [host] [scheme and port]
page() { echo "shell am start -a android.intent.action.VIEW -d ${3:-https://}${2:-harbour.example.com}${4-:8443}$1 com.android.chrome
wait 5"; }

# The site says that the app is its own, so T needs no question. T believes only port 443 and a certificate that Android trusts, so for this part the
# phone finds the site at its own address, and trusts the certificate of the test pages. Both are gone again afterwards.
test_vouch() {
  prepare_pages
  local store=/data/local/tmp/t-store name trusted; name=$(openssl x509 -subject_hash_old -noout -in $OUT/cert.pem)
  # Older ones, such as Android 12, have the certificates here.
  trusted=$(on $phone shell 'ls -d /apex/com.android.conscrypt/cacerts 2> /dev/null || echo /system/etc/security/cacerts' | tr -d '\r')
  on $phone reverse tcp:443 tcp:8443 > /dev/null
  on $phone push $OUT/cert.pem /data/local/tmp/$name.0 > /dev/null 2>&1
  on $phone shell "rm -rf $store; mkdir $store; cp $trusted/* $store; mv /data/local/tmp/$name.0 $store; chmod 755 $store; chmod 644 $store/*
    { cat /system/etc/hosts; echo; echo 127.0.0.1 harbour.example.com; } > /data/local/tmp/t-hosts; chmod 644 /data/local/tmp/t-hosts
    chcon -R u:object_r:system_security_cacerts_file:s0 $store; chcon u:object_r:system_file:s0 /data/local/tmp/t-hosts
    nsenter -t 1 -m -- mount --bind /data/local/tmp/t-hosts /system/etc/hosts
    for z in \$(pidof zygote64 zygote); do nsenter -t \$z -m -- mount --bind $store $trusted; done"
  phone_does 'the site says that this app is its own: the login is offered in it' "$unlocked
$login
see $ANA
shot vouched
tap $ANA
wait 2
tap Log in
see In: $ANA / Kite-Lantern-1"
  on $phone uninstall $SHOP > /dev/null; on $phone install $OUT/shop/quay-other-key.apk > /dev/null
  phone_does 'but not in the same app signed by somebody else' "$unlocked
$login
see Choose a login
never $ANA"
  on $phone uninstall $SHOP > /dev/null; on $phone install $OUT/shop/quay.apk > /dev/null
  on $phone shell "nsenter -t 1 -m -- umount /system/etc/hosts
    for z in \$(pidof zygote64 zygote); do nsenter -t \$z -m -- umount $trusted; done; rm -rf $store /data/local/tmp/t-hosts"
  on $phone reverse --remove tcp:443
}

test_chrome() {
  prepare_pages
  on $phone shell "pm clear com.android.chrome; am set-debug-app --persistent com.android.chrome
    echo 'chrome --disable-fre --no-first-run --no-default-browser-check --ignore-certificate-errors --host-resolver-rules=\"MAP *.example.com 127.0.0.1\"' > /data/local/tmp/chrome-command-line
    chmod 644 /data/local/tmp/chrome-command-line; pm grant com.android.chrome android.permission.POST_NOTIFICATIONS" > /dev/null
  phone_does 'the settings say that Chrome does not let T fill in, and Fix takes you there' "$(page /login)
maybe Use without an account
maybe No thanks
$unlocked
tap [Password settings]
see T fills in your logins
see *Autofill using another service
shot settings
tap =Fix
tap Autofill using another
shot chrome-setting
tap =Restart Chrome
wait 8
$passwords
tap [Password settings]
see It lets T fill in"
  phone_does 'locked, the right site: unlock, and it is filled in' "$(page /login)
tap ?Username
wait 2
shot chrome-locked
tap Unlock T
$unlock
see =$ANA
wait 1
shot chrome-filled
tap Go on
see In: $ANA / Kite-Lantern-1"
  phone_does 'open, the right site: the login is offered' "$unlocked
$(page /login)
tap ?Username
wait 2
shot chrome-offer
tap $ANA
see =$ANA
tap Go on
see In: $ANA / Kite-Lantern-1"
  phone_does 'a look-alike: no offer, and T asks if you are sure' "$unlocked
$(page /login harb0ur.example.com)
tap ?Username
see Choose a login
never $ANA
tap Choose a login
see =harb0ur.example.com
wait 1
shot chrome-choose
tap Harbour Library
see This login is for harbour.example.com
see You are on harb0ur.example.com
shot chrome-sure
tap Cancel
back
wait 2
tap Go on
see In: /"
  phone_does 'a sub-domain, and another name in the same domain, are other sites' "$unlocked
$(page /login login.harbour.example.com)
tap ?Username
see Choose a login
never $ANA
$(page /login library.example.com)
tap ?Username
see Choose a login
never $ANA"
  phone_does 'http, or a page with a field for a code: nothing' "$unlocked
$(page /login harbour.example.com http:// :8081)
tap ?Username
never Choose a login
never $ANA
$(page /code)
tap ?Code
never Choose a login"
  phone_does 'localhost over http: only by choosing' "$unlocked
$(page /login localhost http:// :8081)
tap ?Username
see Choose a login
never $ANA"
  phone_does 'a frame of a look-alike in the right site gets no password' "$unlocked
$(page /frame)
tap ?Username
tap $ANA
see =$ANA
wait 1
shot chrome-frame
tap ?Password
see Choose a login
wait 2
once $ANA"
  phone_does 'the right site in a frame on a look-alike: only the frame is filled in' "$unlocked
$(page /frame harb0ur.example.com)
tap ?Password
tap $ANA
wait 2
shot chrome-frame-other
see ?Username
tap ?Username
see Choose a login
never $ANA"
  phone_does 'the username on one page and the password on the next' "$unlocked
$(page /first)
tap ?Username
tap $ANA
see =$ANA
tap Go on
wait 4
tap ?Password
tap $ANA
wait 2
tap Go on
see In: Kite-Lantern-1"
  phone_does 'a login that is new for T is saved with its site' "$(page /login library.example.com)
$(by_hand Username $BEN)
$(by_hand Password Never-Saved-6)
tap Go on
tap ~(?i)save
$unlock
see =library.example.com
see $BEN
wait 1
shot chrome-save
tap =Save
wait 4
$(page /login library.example.com)
tap ?Username
tap $BEN
see =$BEN
tap Go on
see In: $BEN / Never-Saved-6"
  phone_does 'a new login in two pages is saved with its username' "$(page /first garden.example.com)
$(by_hand Username $BEN)
tap Go on
wait 4
$(by_hand Password Never-Saved-7)
tap Go on
tap ~(?i)save
$unlock
see =garden.example.com
see $BEN
tap =Save
wait 3"
  phone_does 'a sign-up: T makes the password, twice the same' "$unlocked
$(page /signup museum.example.com)
tap ?New password
tap New strong password
see =museum.example.com
type 0=$BEN
scroll Use this password
tap Use this password
wait 3
shot chrome-signup
tap Go on
see ~In: $BEN / (.{12,}) / \1"
  phone_does 'the look-alike, remembered because you asked for it' "$unlocked
$(page /login harb0ur.example.com)
tap ?Username
tap Choose a login
tap Harbour Library
tap Remember for next time
scroll Fill in
wait 1
tap Fill in
see =$ANA
wait 3
$(page /login harb0ur.example.com)
tap ?Username
tap $ANA
see =$ANA"
}

# What was typed, filled in and saved is in no log, notification or list of screens. The names of the sites are in Chrome's own, so those only count for T.
nothing_left_behind() {
  local all=$OUT/left found=0 uid
  uid=$(on $phone shell pm list packages -U $APP | tr -d '\r' | grep "^package:$APP " | sed 's/.*uid://')
  # The test itself writes what it types to the log, under the names of the test tools.
  on $phone shell logcat -d -b all | grep -vE ' (UiObject2|UiDevice|BySelector|ByMatcher|TestRunner|QueryController|InteractionController|Until|WaitMixin|UiAutomation[A-Za-z]*) *: ' > $all-log
  on $phone shell logcat -d -b all --uid=$uid | grep -vE ' (UiObject2|UiDevice|BySelector|ByMatcher|TestRunner|QueryController|InteractionController|Until|WaitMixin|UiAutomation[A-Za-z]*) *: ' > $all-own-log
  on $phone shell dumpsys notification --noredact > $all-notifications
  on $phone shell "dumpsys activity activities; dumpsys activity recents; dumpsys autofill" > $all-activities
  on $phone shell "cat /dev/null \$(find /data/data/$APP -type f) | strings" > $all-own-files
  [ -s $all-own-log ] && [ -s $all-own-files ] || { echo '  nothing to look at'; return 1; }
  for file in $all-*; do
    grep -iE "@example|Never-Saved|Kite-Lantern|correct horse" $file | head -3 | cut -c1-200 | sed "s|^|  $file: |" | grep . && found=1
  done
  for file in $all-own-* $all-notifications; do
    grep -iE "[a-z0-9]+\.example\.com" $file | head -3 | cut -c1-200 | sed "s|^|  $file: |" | grep . && found=1
  done
  return $found
}

test_quiet() {
  on $phone shell setprop debug.t.screenshots 0
  phone_does 'the screens over an app cannot be photographed' "$login
tap Unlock T
see Your passwords are locked
secure 1
$unlock
see =Choose a login
wait 1
secure 1
tap Harbour Library
see This login is for
secure 1"
  phone_does 'T offers nothing on its own screens' "$unlocked
tap [New login]
tap Username
never ~Choose a login|Unlock T|New strong password.*"
  on $phone shell setprop debug.t.screenshots ${SCREENSHOTS:-0}
}

test_devices() {
  local garden="see Harbour Garden"
  phone_does 'a login for the app on the phone' "$unlocked
tap [New login]
type 0=Harbour Garden
type 1=garden.harbour@example.com
type 2=Kite-Lantern-8
scroll =Save
tap =Save
$garden
$login
tap Choose a login
tap Harbour Garden
tap Remember for next time
scroll Fill in
wait 1
tap Fill in
see =garden.harbour@example.com
wait 3"
  prepare $tablet
  that 'the tablet has it' play $tablet <<< "open
tap Sign in with Google
see Fitness
scroll Audiobooks
wait 2
tap Locked
$unlock
$garden"
  # change <new password>
  change() { echo "$passwords
$unlock
tap Harbour Garden
tap =Edit
type 2=$1
scroll =Save
tap =Save
see Until
wait 3"; }
  check 'changed on the tablet while T is in the background of the phone, open: the new password' "$unlocked
home
wait 90
$login
tap garden.harbour
wait 2
tap Log in
see In: garden.harbour@example.com / Kite-Lantern-9" "$(change Kite-Lantern-9)"
  check 'the same, locked: the new password' "$passwords
see Your passwords are locked
home
wait 90
$login
tap Unlock T
$unlock
tap *garden.harbour
wait 2
tap Log in
see In: garden.harbour@example.com / Kite-Lantern-10" "$(change Kite-Lantern-10)"
  check 'changed while the phone has no connection: T says that it can be old, and has the new one as soon as there is a connection' "shell cmd connectivity airplane-mode enable
wait 90
$login
tap Unlock T
$unlock
see =garden.harbour@example.com
shot old
$login
tap Choose a login
see T could not look for changes
shot old-choose
back
shell cmd connectivity airplane-mode disable
wait 15
$login
tap garden.harbour
wait 2
tap Log in
see In: garden.harbour@example.com / Kite-Lantern-11" "$(change Kite-Lantern-11)"
  test_two_versions
}

# After test_devices: the login for the app is changed on both, apart.
test_two_versions() {
  # change_apart <port> <password> <offline>
  change_apart() { play $1 <<< "${3:-}
$passwords
$unlock
tap Harbour Garden
tap =Edit
type 2=$2
scroll =Save
tap =Save
see Until
wait 3"; }
  that 'the tablet changes the login without a connection' change_apart $tablet Kite-Lantern-21 'shell cmd connectivity airplane-mode enable
wait 3'
  that 'and the phone changes it too' change_apart $phone Kite-Lantern-22
  that 'the tablet has a connection again' play $tablet <<< "shell cmd connectivity airplane-mode disable
wait 3
$passwords
$unlock
see Two versions
wait 3"
  phone_does 'a login with two versions is not offered; you choose which one' "$unlocked
see Two versions
$login
see Choose a login
never garden.harbour
tap Choose a login
see For Quay
see Two versions
tap Harbour Garden
see Which version?
wait 1
shot which-version
tap =Cancel"
  phone_does 'a new password for it: T says that it has to be settled first' "$login
type 0=garden.harbour@example.com
type 1=Never-Saved-23
tap Log in
tap ~(?i)save
$unlock
see Save this login?
see This place already has a login with two versions: garden.harbour@example.com
wait 1
shot save-two-versions
tap Not now
see In: garden"
  phone_does 'typed like one of the two versions: T has it already, and asks nothing' "$login
type 0=garden.harbour@example.com
type 1=Kite-Lantern-21
tap Log in
tap ~(?i)save
$unlock
see In: garden
never Save this login?"
  phone_does 'T makes a new password for it: it says the same' "$unlocked
$(form $SHOP/.Forms signup)
tap ?Choose a password
tap New strong password
see This place already has a login with two versions
wait 1
shot new-two-versions"
}

on $phone shell 'settings put global stay_on_while_plugged_in 3; input keyevent WAKEUP; wm dismiss-keyguard'
for part in ${@:-vouch apps saves fakes chrome quiet devices}; do
  vault_with_a_login
  "test_$part"
  that 'nothing of all this in the logs, the notifications, the list of screens or the readable files of T' nothing_left_behind
  [ "${SCREENSHOTS:-0}" = 0 ] || on $phone pull /sdcard/Android/data/$APP/files/. $OUT/shots > /dev/null
done
# Otherwise the next test can find this app in front.
on $phone uninstall $SHOP > /dev/null
exit $failed
