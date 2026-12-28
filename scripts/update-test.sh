#!/usr/bin/env bash
# Does T install only an update with the second signature? Uses a debug build that reads its releases from this PC,
# and keys that are made here and thrown away. Never the real ones, never GitHub.
#
# Before it: a phone emulator on port 5556 (AVD t_api31), JAVA_HOME (17) and ANDROID_HOME. It replaces the debug T on it.
set -uo pipefail
export MSYS_NO_PATHCONV=1
cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}"
ADB="$SDK/platform-tools/adb"
SIGNER="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)/lib/apksigner.jar"
APP=io.github.tomasmendes94.everything.debug
OUT=build/update-test
PORT=8790
failed=0 checks=0

on() { "$ADB" -s emulator-5556 "$@"; }
that() {
  local what=$1; shift; checks=$((checks + 1))
  if "$@"; then echo "PASS  $checks. $what"; else echo "FAIL  $checks. $what"; failed=1; on exec-out screencap -p > "$OUT/$checks-failed.png"; fi
}
# Removed first: after a dump that fails, the screen before would be read again.
screen() { on shell 'rm -f /sdcard/screen.xml; uiautomator dump /sdcard/screen.xml > /dev/null 2>&1; cat /sdcard/screen.xml 2>/dev/null'; }
sees() { for _ in $(seq 20); do screen | grep -qF "$1" && return; sleep 1; done; return 1; }
# Scrolls down until the text or the description is there, and taps it.
tap() {
  local at
  for _ in 1 2 3 4 5 6; do
    at=$(screen | grep -oE "(text|content-desc)=\"$1\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]" | head -1 | grep -oE '[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | tr -c '0-9\n' ' ')
    [ -n "$at" ] && set -- $at && on shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2)) && sleep 2 && return
    on shell input swipe 500 1600 500 900 300; sleep 1
  done
  return 1
}
version() { on shell dumpsys package $APP | grep -m1 versionName | tr -d '\r ' | cut -d= -f2; }
# What T shows after it has asked for the newest release.
check_for_updates() {
  on shell "am force-stop $APP; am start -n $APP/io.github.tomasmendes94.everything.MainActivity" > /dev/null; sleep 3
  : > $OUT/requests
  sees 'content-desc="Settings"' && tap Settings && tap 'Check for updates'
}
# publish <signing key, or none>: version 0.0.3 as the newest release
publish() {
  rm -rf $OUT/www; mkdir -p $OUT/www/latest/download $OUT/www/download/v0.0.3
  node --input-type=module -e '
    import { createHash, sign } from "node:crypto"
    import { readFileSync, writeFileSync } from "node:fs"
    import { loadKey } from "./scripts/sign-release.mjs"
    const [out, key] = process.argv.slice(1)
    const apk = readFileSync(out + "/next.apk")
    const json = JSON.stringify({ versionCode: 3, versionName: "0.0.3", sha256: createHash("sha256").update(apk).digest("hex") })
    for (const dir of [out + "/www/latest/download/", out + "/www/download/v0.0.3/"]) {
      writeFileSync(dir + "version.json", json)
      writeFileSync(dir + "T.apk", apk)
      if (key !== "none") writeFileSync(dir + "version.json.sig", sign("sha256", Buffer.from(json), loadKey(key, "only for this test")).toString("base64") + "\n")
    }' "$OUT" "$1"
}
refused() { # refused <what T says>
  sees "Could not update: $1" && [ "$(version)" = 0.0.2 ]
}
not_downloaded() { grep -q version.json $OUT/requests && ! grep -q T.apk $OUT/requests; }

mkdir -p $OUT
KEYS=$(cygpath -m "$(mktemp -d)" 2>/dev/null || mktemp -d)
node --input-type=module -e '
  import { writeFileSync } from "node:fs"
  import { newKey } from "./scripts/sign-release.mjs"
  const [dir, out] = process.argv.slice(1)
  writeFileSync(out + "/second-key.txt", newKey(dir + "/right.key", "only for this test") + "\n")
  newKey(dir + "/wrong.key", "only for this test")' "$KEYS" "$OUT" || exit 1
"$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYS/apk.p12" -storepass throwaway -alias t -keyalg RSA -keysize 2048 -validity 2 -dname CN=test > /dev/null 2>&1 || exit 1

echo 'Building two versions'
for v in 0.0.3:next 0.0.2:base; do
  ./gradlew :app:assembleDebug -q -Pt.version=${v%:*} -Pt.secondKey=$OUT/second-key.txt -Pt.releases=http://127.0.0.1:$PORT || exit 1
  "$JAVA_HOME/bin/java" -jar "$SIGNER" sign --ks "$KEYS/apk.p12" --ks-pass pass:throwaway --out $OUT/${v#*:}.apk app/build/outputs/apk/debug/app-debug.apk || exit 1
done

# The releases, as GitHub would serve them. What was asked for is written down.
node -e '
  const { createServer } = require("node:http"), { readFile, appendFileSync } = require("node:fs")
  createServer((request, response) => {
    appendFileSync(process.argv[1] + "/requests", request.url + "\n")
    readFile(process.argv[1] + "/www" + request.url, (error, data) => { response.statusCode = error ? 404 : 200; response.end(data) })
  }).listen(Number(process.argv[2]), "127.0.0.1")' $OUT $PORT &
server=$!
trap 'kill $server; on reverse --remove tcp:$PORT; rm -rf "$KEYS"' EXIT
on reverse tcp:$PORT tcp:$PORT > /dev/null

on uninstall $APP > /dev/null 2>&1
on install $OUT/base.apk > /dev/null || exit 1
on shell "pm grant $APP android.permission.POST_NOTIFICATIONS 2>/dev/null; appops set $APP REQUEST_INSTALL_PACKAGES allow; settings put global hide_error_dialogs 1; input keyevent WAKEUP; wm dismiss-keyguard"
# Something of yours, to see that it is still there afterwards.
on shell "run-as $APP sh -c 'mkdir -p files && echo kept > files/mine'"

publish none
check_for_updates
that 'without a second signature: refused, and T says why' refused 'This update has no second signature'
that 'and nothing is downloaded' not_downloaded

publish "$KEYS/wrong.key"
check_for_updates
that 'signed with another key: refused' refused 'The second signature of this update is wrong'
that 'and nothing is downloaded' not_downloaded

publish "$KEYS/right.key"
printf 'swapped' >> $OUT/www/download/v0.0.3/T.apk
check_for_updates
that 'a good signature is offered' sees 'Version 0.0.3 is ready'
tap 'Update now'
that 'an APK swapped after signing: not installed' refused 'The download is damaged'

publish "$KEYS/right.key"
check_for_updates
tap 'Update now'
for _ in $(seq 60); do [ "$(version)" = 0.0.3 ] && break; screen | grep -q 'text="Update"' && tap Update; sleep 2; done
that 'with the right signature T goes from 0.0.2 to 0.0.3' eval '[ "$(version)" = 0.0.3 ]'
that 'and keeps your data' eval '[ "$(on shell "run-as $APP cat files/mine" | tr -d "\r")" = kept ]'

# The way out when the second key is lost: the APK installed by hand. Android only asks for the key of the app itself.
on uninstall $APP > /dev/null 2>&1
on install $OUT/base.apk > /dev/null
on shell "run-as $APP sh -c 'mkdir -p files && echo kept > files/mine'"
on install -r $OUT/next.apk > /dev/null
that 'installed by hand over T, without any second signature' eval '[ "$(version)" = 0.0.3 ]'
that 'your data stays' eval '[ "$(on shell "run-as $APP cat files/mine" | tr -d "\r")" = kept ]'
exit $failed
