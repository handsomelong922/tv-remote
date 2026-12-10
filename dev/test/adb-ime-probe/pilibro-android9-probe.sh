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
kotlinc fixture/PhoneWire.kt "$repo/app/android/src/main/kotlin/dev/tvremote/phone/remote/"{AdbImeManual,GuardedLiveClient}.kt \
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

# General live path on a real Android 9 editor, never a per-app shortcut.
encode() {
    if [[ -z "$1" ]]; then printf '%s\n' -; else printf '%s' "$1" | base64 -w0 | tr '+/' '-_'; fi
}
await_receipt() {
    local r
    for i in {1..8}; do
        r=$(query live_verify --es field "$1" --es step "$2")
        case "$r" in
          confirmed) return ;;
          waiting) sleep 0.08 ;;
          *) printf 'Unexpected live receipt: %s\n' "$r" >&2; return 1 ;;
        esac
    done
    return 1
}
live_send() {
    local r
    r=$(query live_send --es field "$1" --es body "$(encode "$2")" --es step "$3")
    [[ "$r" == submitted ]] || { printf 'Unexpected live dispatch: %s\n' "$r" >&2; return 1; }
    await_receipt "$1" "$3"
}
start --ez plainPrefilled true
await_field >/dev/null
session=$(query live_begin)
[[ "$session" =~ ^session:([0-9a-f-]{36})$ ]]
token=${BASH_REMATCH[1]}
long=$(python3 -c 'print("中文长段test🙂" * 120, end="")')
live_send "$token" "$long" 1
[[ $(query live_verify --es field "$token" --es step 1) == confirmed ]]
[[ $(query live_send --es field "$token" --es body "$(encode "$long")" --es step 1) == confirmed ]]
live_send "$token" "${long%🙂}" 2
live_send "$token" "" 3
live_send "$token" '重输ABC🙂' 4
[[ $(query live_send --es field "$token" --es body "$(encode '任意中间替换')" --es step 5) == unsupported_edit ]]
ad shell uiautomator dump /data/local/tmp/tvr-ime-bridge-fixture.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-ime-bridge-fixture.xml >"$tmp/live.xml"
python3 - "$tmp/live.xml" <<'PY_LIVE'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc") == "TV Remote fixture input" and n.get("text") == "中文重输ABC🙂" for n in E.parse(sys.argv[1]).iter("node"))
print("Live long paste, whole-emoji backspace, delete-to-empty and retype passed on Android 9; existing text was preserved.")
PY_LIVE
start --ez plainEmpty true
await_field >/dev/null
[[ $(query live_send --es field "$token" --es body "$(encode '不应写入')" --es step 5) == stale_field ]]
start
await_field >/dev/null
[[ $(query live_begin) == no_selection ]]
echo "A stale live session and a selected old range cannot be edited."

start --ez plainPrefilled true
await_field >/dev/null
results=$(submit --live "$long" "${long%🙂}" "" "重新输入甲🙂" "重新输入乙🙂")
[[ $(grep -c -x APPLIED <<<"$results") == 5 ]]
ad shell uiautomator dump /data/local/tmp/tvr-ime-bridge-fixture.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-ime-bridge-fixture.xml >"$tmp/phone-live.xml"
python3 - "$tmp/phone-live.xml" <<'PHONE_LIVE'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc") == "TV Remote fixture input" and n.get("text") == "中文重新输入乙🙂" for n in E.parse(sys.argv[1]).iter("node"))
print("Actual phone protocol + Android 9 editor: long text, delete, retype and replace echoed correctly.")
PHONE_LIVE

# Real public client, clean emulator only. Never launch search results or sign in.
pili="${PILIBRO_FIXTURE_APK:?verified test fixture APK required}"
pkg=org.BroTech.gege.pilibro
"$bt/aapt2" dump badging "$pili" > "$tmp/pili.badging"
grep -F "name='$pkg'" "$tmp/pili.badging"
ad shell svc wifi disable
ad shell svc data disable
for i in {1..15}; do
    ad shell dumpsys connectivity > "$tmp/conn"
    if grep -Fq 'Active default network: none' "$tmp/conn"; then break; fi
    sleep 1
done
grep -Fq 'Active default network: none' "$tmp/conn" || { echo 'Isolation unavailable, not launching third-party APK'; exit 1; }
ad install "$pili"
# No keyword in the URI: open the application's real editable search page, not a query.
ad shell am start -W -a android.intent.action.VIEW -d bilibili://search/ -p "$pkg"
field=none
for i in {1..10}; do
    field=$(query probe)
    if [[ "$field" == field:* ]]; then break; fi
    sleep 1
done
if [[ "$field" == field:* ]]; then
    echo "PiliBro exposed an eligible Android InputConnection."
    result=$(submit '中文验证ABC')
    printf 'PiliBro manual text protocol: %s\n' "$result"
else
    printf 'PiliBro field result: %s\n' "$field"
fi
ad shell dumpsys input_method | grep -m8 -E 'mCurMethodId=|mInputShown=|inputType=|imeOptions=' || true
ad shell uiautomator dump /data/local/tmp/tvr-ime-bridge-fixture.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-ime-bridge-fixture.xml >"$tmp/pili.xml"
python3 - "$tmp/pili.xml" <<'PY_PILI'
import sys, xml.etree.ElementTree as ET
nodes=list(ET.parse(sys.argv[1]).iter('node'))
focus=[(n.get('package'), n.get('class')) for n in nodes if n.get('focused')=='true']
print("Focused editor classes:",focus)
print("PiliBro synthetic Chinese visible in UI:", any(n.get('package')=='org.BroTech.gege.pilibro' and '中文验证ABC' in (n.get('text') or '') for n in nodes))
print("PiliBro actionable semantics:", [(n.get('text'),n.get('content-desc')) for n in nodes if n.get('package')=='org.BroTech.gege.pilibro' and (n.get('text') or n.get('content-desc'))][:18])
PY_PILI
ad uninstall "$pkg" >/dev/null