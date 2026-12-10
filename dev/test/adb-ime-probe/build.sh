#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
# Output is unsigned; emulator harness signs with a disposable key.
out=${1:?absolute output directory required}
mkdir -p "$out"/{classes,dex}
jar=${ANDROID_JAR:-"${ANDROID_HOME:?}/platforms/android-35/android.jar"}
bt=${ANDROID_BUILD_TOOLS:-"${ANDROID_HOME:?}/build-tools/35.0.0"}
javac --release 8 -encoding UTF-8 -cp "$jar" -d "$out/classes" src/dev/tvremote/adbime/*.java
javac -encoding UTF-8 -cp "$jar:$out/classes" -d "$out" FieldPolicyTest.java GuardedTailTest.java
java -cp "$out:$out/classes" dev.tvremote.adbime.FieldPolicyTest
java -cp "$out:$out/classes" dev.tvremote.adbime.GuardedTailTest
"$bt/d8" --lib "$jar" --min-api 28 --output "$out/dex" "$out/classes"/dev/tvremote/adbime/*.class
"$bt/aapt2" compile --dir res -o "$out/res.zip"
rm -f "$out/bridge-unsigned.apk"
"$bt/aapt2" link -I "$jar" --manifest AndroidManifest.xml "$out/res.zip" -o "$out/bridge-unsigned.apk"
(cd "$out/dex"; zip -qj "$out/bridge-unsigned.apk" classes.dex)
