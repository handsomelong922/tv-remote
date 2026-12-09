#!/usr/bin/env bash
# Test-only fixtures. Run only on a selected Android TV emulator, never on a user's real TV.
set -euo pipefail
cd "$(dirname "$0")"
serial=${1:?pass emulator serial}
[[ "$serial" == emulator-* ]]
sdk=${ANDROID_HOME:?ANDROID_HOME is required}
bt="$sdk/build-tools/35.0.0"
ad() { "$sdk/platform-tools/adb" -s "$serial" "$@"; }
[[ $(ad shell getprop ro.build.version.sdk | tr -d '\r') == 28 ]]
tmp=$(mktemp -d)
cleanup() {
    ad shell rm -f /data/local/tmp/tvr-focused-text-probe.jar /data/local/tmp/tvr-focus-test.xml >/dev/null 2>&1 || true
    ad uninstall dev.tvremote.probe >/dev/null 2>&1 || true
    rm -rf "$tmp"
}
trap cleanup EXIT
platform="$sdk/platforms/android-35/android.jar"
mkdir -p "$tmp"/{probe,fixture,dex}
javac -source 8 -target 8 -Xlint:-options -classpath "$platform" -d "$tmp/probe" dev/tvremote/prototype/{FocusedTextProbe,SelectionEdit}.java
javac -source 8 -target 8 -Xlint:-options -classpath "$platform" -d "$tmp/fixture" fixture/dev/tvremote/probe/FieldFixture.java
"$bt/d8" --lib "$platform" --min-api 26 --output "$tmp/probe.jar" $(find "$tmp/probe" -name '*.class')
"$bt/d8" --lib "$platform" --min-api 26 --output "$tmp/dex" "$tmp/fixture/dev/tvremote/probe/FieldFixture.class"
"$bt/aapt2" link -I "$platform" --manifest fixture/AndroidManifest.xml -o "$tmp/fixture-unsigned.apk"
(cd "$tmp/dex"; zip -qj "$tmp/fixture-unsigned.apk" classes.dex)
"$bt/zipalign" -f 4 "$tmp/fixture-unsigned.apk" "$tmp/fixture-aligned.apk"
keytool -genkeypair -keystore "$tmp/fixture.jks" -alias fixture -storepass fixturetest -keypass fixturetest -keyalg RSA -keysize 2048 -validity 2 -dname 'CN=Disposable test fixture' >/dev/null
"$bt/apksigner" sign --ks "$tmp/fixture.jks" --ks-pass pass:fixturetest --key-pass pass:fixturetest --out "$tmp/fixture.apk" "$tmp/fixture-aligned.apk"
ad install -r "$tmp/fixture.apk"
ad push "$tmp/probe.jar" /data/local/tmp/tvr-focused-text-probe.jar
submit() {
    python -c 'import struct,sys;t="中文,TV123!".encode();sys.stdout.buffer.write(struct.pack(">I",len(t))+t)' |
       ad shell -T 'CLASSPATH=/data/local/tmp/tvr-focused-text-probe.jar app_process / dev.tvremote.prototype.FocusedTextProbe'
}
ad shell am start -W -n dev.tvremote.probe/.FieldFixture
[[ "$(submit | tr -d '\r')" == inserted ]]
ad shell uiautomator dump /data/local/tmp/tvr-focus-test.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-focus-test.xml >"$tmp/ui.xml"
python - "$tmp/ui.xml" <<'PY'
import sys, xml.etree.ElementTree as E
nodes=list(E.parse(sys.argv[1]).iter("node"))
assert any(n.get("content-desc")=="TV Remote fixture input" and n.get("text")=="前中文,TV123!后" for n in nodes), "focused value did not match"
print("Android 9 confirmed mixed Unicode insertion preserved surrounding text.")
PY
ad shell am force-stop dev.tvremote.probe
ad shell am start -W -n dev.tvremote.probe/.FieldFixture --ez password true
[[ "$(submit | tr -d '\r')" == not_started ]]
echo 'Password field was left alone.'
