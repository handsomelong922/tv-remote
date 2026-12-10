#!/usr/bin/env bash
# Opt-in installation and input-method selection, on a disposable API 28 emulator only.
set -euo pipefail
cd "$(dirname "$0")"
[[ ${1:?pass emulator-5554} == emulator-5554 ]]
sdk="${ANDROID_HOME:?}"
bt="$sdk/build-tools/35.0.0"
jar="$sdk/platforms/android-35/android.jar"
ad() { "$sdk/platform-tools/adb" -s emulator-5554 "$@"; }
[[ $(ad shell getprop ro.build.version.sdk | tr -d '\r') == 28 ]]
[[ $(ad shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
tmp=$(mktemp -d)
original=$(ad shell settings get secure default_input_method | tr -d '\r')
cleanup() {
    if [[ "$original" != null && -n "$original" ]]; then ad shell ime set "$original" >/dev/null 2>&1 || true; fi
    ad uninstall dev.tvremote.adbime >/dev/null 2>&1 || true
    ad uninstall org.BroTech.gege.pilibro >/dev/null 2>&1 || true
    ad uninstall dev.tvremote.probe >/dev/null 2>&1 || true
    ad shell rm -f /data/local/tmp/tvr-ime-bridge-fixture.xml >/dev/null 2>&1 || true
    rm -rf "$tmp"
}
trap cleanup EXIT
bash build.sh "$tmp/bridge"
mkdir -p "$tmp/fixture-classes" "$tmp/fixture-dex"
javac --release 8 -encoding UTF-8 -cp "$jar" -d "$tmp/fixture-classes" fixture/FieldFixture.java fixture/UnprivilegedSender.java
"$bt/d8" --lib "$jar" --min-api 28 --output "$tmp/fixture-dex" "$tmp/fixture-classes/dev/tvremote/probe/"*.class
"$bt/aapt2" link -I "$jar" --manifest fixture/AndroidManifest.xml -o "$tmp/fixture-unsigned.apk"
(cd "$tmp/fixture-dex"; zip -qj "$tmp/fixture-unsigned.apk" classes.dex)
keytool -genkeypair -keystore "$tmp/test.jks" -alias fixture -storepass fixturetest -keypass fixturetest -keyalg RSA -keysize 2048 -validity 2 -dname 'CN=Disposable IME fixture' >/dev/null
sign() {
    "$bt/zipalign" -f 4 "$1" "$tmp/aligned.apk"
    "$bt/apksigner" sign --ks "$tmp/test.jks" --ks-pass pass:fixturetest --key-pass pass:fixturetest --out "$2" "$tmp/aligned.apk"
}
sign "$tmp/fixture-unsigned.apk" "$tmp/fixture.apk"
sign "$tmp/bridge/bridge-unsigned.apk" "$tmp/bridge.apk"
ad install "$tmp/fixture.apk"
ad install "$tmp/bridge.apk"
ime_id=dev.tvremote.adbime/.BridgeIme
for i in {1..15}; do
    ad shell ime list -a -s | tr -d '\r' > "$tmp/methods"
    if grep -Fxq "$ime_id" "$tmp/methods"; then break; fi
    sleep 1
done
grep -Fx "$ime_id" "$tmp/methods"
# API 28 emulators can retain a default IME id not present yet after first boot.
# Reset only on this disposable emulator, before selecting the test IME.
if [[ -n "$original" && "$original" != null ]] && ! grep -Fxq "$original" "$tmp/methods"; then
    ad shell ime reset
fi
ad shell ime enable "$ime_id"
ad shell ime set "$ime_id"
[[ $(ad shell settings get secure default_input_method | tr -d '\r') == "$ime_id" ]]
query() {
    ad shell am broadcast -n dev.tvremote.adbime/.ShellCommand -a dev.tvremote.adbime.SHELL_COMMAND --es op "$@" |
        tr -d '\r' | sed -n 's/.*data="\([^"]*\)".*/\1/p'
}
start() {
    ad shell am start -W -S -n dev.tvremote.probe/.FieldFixture "$@" >/dev/null
}
await_field() {
    local result
    for attempt in {1..15}; do
        result=$(query probe)
        if [[ "$result" =~ ^field:[0-9a-f-]{36}$ ]]; then printf '%s\n' "${result#field:}"; return; fi
        sleep 1
    done
    printf 'No active input connection: %s\n' "$result" >&2
    return 1
}
body=$(python3 -c 'import base64; print(base64.urlsafe_b64encode("你好ABC123🙂".encode()).decode())')
start --ez plainEmpty true
first=$(await_field)
echo "An active non-password input connection is ready."
denied=$(ad shell am broadcast -n dev.tvremote.probe/.UnprivilegedSender --es field "$first" | tr -d '\r')
grep -q 'data="queued"' <<<"$denied"
for i in {1..15}; do
    ad logcat -d -s TvrPermissionFixture:I >"$tmp/permission.log"
    if grep -Eq "permission_blocked|received_unexpected" "$tmp/permission.log"; then break; fi
    sleep 1
done
cat "$tmp/permission.log"
grep -q "permission_blocked" "$tmp/permission.log"
! grep -q "received_unexpected" "$tmp/permission.log"
echo "An ordinary app could not invoke the text receiver, even with the current token."
repo=$(git rev-parse --show-toplevel)
kotlinc fixture/PhoneWire.kt "$repo/app/android/src/main/kotlin/dev/tvremote/phone/remote/"{AdbImeManual,PiliBroSearch}.kt \
    -include-runtime -d "$tmp/phone-wire.jar"
submit() { java -jar "$tmp/phone-wire.jar" "$sdk/platform-tools/adb" emulator-5554 "$@"; }
send_result=$(submit '你好ABC123🙂')
printf 'Phone text protocol: %s\n' "$send_result"
[[ "$send_result" == CONFIRMED ]]
[[ $(query commit --es field "$first" --es body "$body") == stale_field ]]
ad shell uiautomator dump /data/local/tmp/tvr-ime-bridge-fixture.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-ime-bridge-fixture.xml >"$tmp/tree.xml"
python3 - "$tmp/tree.xml" <<'PY'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc") == "TV Remote fixture input" and n.get("text") == "你好ABC123🙂" for n in E.parse(sys.argv[1]).iter("node"))
print("Android 9 application field received the exact mixed Unicode text once.")
PY
second=$(await_field)
start --ez plainEmpty true
third=$(await_field)
[[ "$second" != "$third" ]]
[[ $(query commit --es field "$second" --es body "$body") == stale_field ]]
[[ $(query commit --es field "$third" --es body '_w') == invalid_text ]]
start --ez password true
for attempt in {1..6}; do
    state=$(query probe)
    [[ "$state" != no_field ]] || break
    sleep 1
done
[[ "$state" == no_field ]]
[[ $(query commit --es field "$third" --es body "$body") == no_field ]]
[[ $(submit '不要填密码') == NO_FIELD ]]
echo "Focus changes and password editors were rejected."

start --ez plainEmpty true
await_field >/dev/null
long=$(python3 -c 'print("山河你好ABCDE乐🙂" * 100, end="")')
long_result=$(submit "$long")
printf 'Long Android 9 field confirmation: %s\n' "$long_result"
[[ "$long_result" == CONFIRMED ]]
ad shell uiautomator dump /data/local/tmp/tvr-ime-bridge-fixture.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-ime-bridge-fixture.xml >"$tmp/long.xml"
python3 - "$tmp/long.xml" "$long" <<'PYLONG'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc") == "TV Remote fixture input" and n.get("text") == sys.argv[2] for n in E.parse(sys.argv[1]).iter("node"))
print("The full long mixed draft appeared in the TV field, without duplicates.")
PYLONG

mkdir -p "$tmp/pili-classes" "$tmp/pili-dex"
javac --release 8 -encoding UTF-8 -cp "$jar" -d "$tmp/pili-classes" pilibro-fixture/RouteFixture.java
"$bt/d8" --lib "$jar" --min-api 28 --output "$tmp/pili-dex" "$tmp/pili-classes/org/BroTech/gege/pilibro/RouteFixture.class"
"$bt/aapt2" link -I "$jar" --manifest pilibro-fixture/AndroidManifest.xml -o "$tmp/pili-unsigned.apk"
(cd "$tmp/pili-dex"; zip -qj "$tmp/pili-unsigned.apk" classes.dex)
sign "$tmp/pili-unsigned.apk" "$tmp/pili.apk"
ad install "$tmp/pili.apk"
if [[ -n "$original" && "$original" != null ]] && grep -Fxq "$original" "$tmp/methods"; then
    ad shell ime set "$original"
    [[ $(submit "" check) == IME_NOT_SELECTED ]]
    echo "Phone correctly identified a selected keyboard other than TV Remote Input."
fi
for query_text in "你好 & +'%" "下集2026?"; do
    [[ $(submit "$query_text" pili) == OPENED ]]
    ad shell uiautomator dump /data/local/tmp/tvr-ime-bridge-fixture.xml >/dev/null
    ad exec-out cat /data/local/tmp/tvr-ime-bridge-fixture.xml >"$tmp/uri.xml"
    python3 - "$tmp/uri.xml" "$query_text" <<'PYURI'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc") == "PiliBro route fixture" and n.get("text") == sys.argv[2] for n in E.parse(sys.argv[1]).iter("node"))
PYURI
done
echo "Android 9 fixture received exact Unicode search terms on cold and warm launch."
