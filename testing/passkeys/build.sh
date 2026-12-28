#!/usr/bin/env bash
# Builds the test app without Gradle, so that it is no part of T, as testing/shop/build.sh does: jetty.apk, jetty-other-key.apk (the same app, signed by
# somebody else) and firefox.apk (the same app, but it calls itself Firefox). The keys are made here and thrown away with the folder.
set -euo pipefail
cd "$(dirname "$0")"
SDK=$(cygpath -m "${ANDROID_HOME:-$LOCALAPPDATA/Android/Sdk}" 2> /dev/null || echo "$ANDROID_HOME")
TOOLS=$SDK/build-tools/35.0.0 JAR=$SDK/platforms/android-36/android.jar
BIN=${JAVA_HOME:?set it to a JDK 17}/bin
OUT=../../build/passkeys/app
export JAVA_OPTS='' MSYS_NO_PATHCONV=1
rm -rf $OUT && mkdir -p $OUT/classes
java() { "$BIN/java" "$@"; }

"$BIN/javac" -nowarn --release 11 -classpath "$JAR" -d $OUT/classes src/com/example/jetty/*.java 2>&1 | grep -v '^Note' || true
java -cp "$TOOLS/lib/d8.jar" com.android.tools.r8.D8 --release --lib "$JAR" --min-api 34 --output $OUT $OUT/classes/com/example/jetty/*.class
for key in mine other; do
  "$BIN/keytool" -genkeypair -keystore $OUT/$key.jks -storepass only-a-test -alias t -keyalg EC -groupname secp256r1 -dname "CN=$key" -validity 3650 2> /dev/null
done
# apk <name> <package> <key>
apk() {
  "$TOOLS/aapt2" link -o $OUT/$1.zip -I "$JAR" --manifest AndroidManifest.xml --rename-manifest-package $2
  "$BIN/jar" uf $OUT/$1.zip -C $OUT classes.dex
  "$TOOLS/zipalign" -f 4 $OUT/$1.zip $OUT/$1.apk
  java -jar "$TOOLS/lib/apksigner.jar" sign --ks $OUT/$3.jks --ks-pass pass:only-a-test $OUT/$1.apk
  rm -f $OUT/$1.zip $OUT/$1.apk.idsig
}
apk jetty com.example.jetty mine
apk jetty-other-key com.example.jetty other
apk firefox org.mozilla.firefox mine
java -jar "$TOOLS/lib/apksigner.jar" verify --print-certs $OUT/jetty.apk | grep -m1 'SHA-256' | grep -oE '[0-9a-f]{64}' > $OUT/certificate.txt
ls $OUT/*.apk
