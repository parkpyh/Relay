#!/bin/bash
set -eu
cd "$(dirname "$0")"
B="${ANDROID_HOME:?}/build-tools/35.0.0"
A="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir -p out/classes
"$B/aapt2" compile --dir res -o out/res.zip
"$B/aapt2" link -I "$A" --manifest AndroidManifest.xml -A assets -o out/base.apk out/res.zip
if [ -n "${ECJ:-}" ]; then java -jar "$ECJ" -proc:none -8 -cp "$A" -d out/classes *.java; else javac -source 8 -target 8 -cp "$A" -d out/classes *.java; fi
"$B/d8" --lib "$A" --min-api 30 --output out out/classes/io/relay/pocket/*.class
(cd out; zip -q base.apk classes.dex)
"$B/zipalign" -f 4 out/base.apk out/aligned.apk
"$B/apksigner" sign --ks "$SIGN_STORE" --ks-pass env:SIGN_PASS --out Relay.apk out/aligned.apk
"$B/apksigner" verify --verbose Relay.apk
