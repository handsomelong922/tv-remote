#!/usr/bin/env bash
# Test-only fixtures. Run only on a selected Android TV emulator, never on a user's real TV.
set -euo pipefail
cd "$(dirname "$0")"
serial=${1:?pass emulator serial}
[[ "$serial" == emulator-5554 ]]
sdk=${ANDROID_HOME:?ANDROID_HOME is required}
bt="$sdk/build-tools/35.0.0"
ad() { "$sdk/platform-tools/adb" -s "$serial" "$@"; }
[[ $(ad shell getprop ro.build.version.sdk | tr -d '\r') == 28 ]]
tmp=$(mktemp -d)
cleanup() {
    ad shell rm -f /data/local/tmp/tvr-focus-test.xml >/dev/null 2>&1 || true
    ad uninstall dev.tvremote.probe >/dev/null 2>&1 || true
    rm -rf "$tmp"
}
trap cleanup EXIT
platform="$sdk/platforms/android-35/android.jar"
mkdir -p "$tmp"/{probe,fixture,dex}
repo=$(git rev-parse --show-toplevel)
helper="$repo/app/android/src/focusedEdit/java/dev/tvremote/focused"
core="$repo/app/shared/src/main/kotlin/dev/tvremote/core/picture"
mkdir -p "$tmp/baseline-src" "$tmp/baseline-classes"
for f in FocusedText FocusedTextPolicy SelectionEdit; do
    git show "baba2ec75dab922a9bb4f2b45c76b5d2de8f0470:${helper#"$repo/"}/$f.java" > "$tmp/baseline-src/$f.java"
done
javac -source 8 -target 8 -Xlint:-options -classpath "$platform" -d "$tmp/baseline-classes" "$tmp/baseline-src/"*.java
"$bt/d8" --lib "$platform" --min-api 26 --output "$tmp/baseline.jar" $(find "$tmp/baseline-classes" -name '*.class')
javac -source 8 -target 8 -Xlint:-options -classpath "$platform" -d "$tmp/probe" "$helper/"*.java
javac -source 8 -target 8 -Xlint:-options -classpath "$platform" -d "$tmp/fixture" fixture/dev/tvremote/probe/FieldFixture.java
"$bt/d8" --lib "$platform" --min-api 26 --output "$tmp/probe.jar" $(find "$tmp/probe" -name '*.class')
"$bt/d8" --lib "$platform" --min-api 26 --output "$tmp/dex" "$tmp/fixture/dev/tvremote/probe/FieldFixture.class"
"$bt/aapt2" link -I "$platform" --manifest fixture/AndroidManifest.xml -o "$tmp/fixture-unsigned.apk"
(cd "$tmp/dex"; zip -qj "$tmp/fixture-unsigned.apk" classes.dex)
"$bt/zipalign" -f 4 "$tmp/fixture-unsigned.apk" "$tmp/fixture-aligned.apk"
keytool -genkeypair -keystore "$tmp/fixture.jks" -alias fixture -storepass fixturetest -keypass fixturetest -keyalg RSA -keysize 2048 -validity 2 -dname 'CN=Disposable test fixture' >/dev/null
"$bt/apksigner" sign --ks "$tmp/fixture.jks" --ks-pass pass:fixturetest --key-pass pass:fixturetest --out "$tmp/fixture.apk" "$tmp/fixture-aligned.apk"
ad install -r "$tmp/fixture.apk"
command -v kotlinc >/dev/null
kotlinc wire/*.kt "$core/"{FocusedTextEdit,FocusedEditorInstall}.kt -include-runtime -d "$tmp/wire-fixture.jar"
submit() {
    java -jar "$tmp/wire-fixture.jar" "$sdk/platform-tools/adb" "$serial" "${probe_path:-$tmp/probe.jar}" "$1" "$2" "${delivery_mode:-manual}"
}
wait_fixture() {
    for attempt in {1..12}; do
        if ad shell dumpsys window windows >"$tmp/windows" &&
            grep -E 'mCurrentFocus=.*dev\.tvremote\.probe' "$tmp/windows" >/dev/null; then return; fi
        sleep 1
    done
    grep -E 'mCurrentFocus|mFocusedApp' "$tmp/windows" | tail -5 || true
    return 1
}
needed() {
    local result=''
    for attempt in {1..4}; do
        result=$(submit "$1" "$2" | tr -d '\r')
        [[ "$result" == not_started ]] || break
        sleep 1
    done
    printf '%s\n' "$result"
}
ad shell am start -W -S -n dev.tvremote.probe/.FieldFixture --ez plainEmpty true
wait_fixture
probe_path="$tmp/baseline.jar"
result=$(needed "" '你好ABC123')
printf 'Released helper, empty no-hint Android 9 manual send: %s\n' "$result"
[[ "$result" == not_started ]]
unset probe_path
result=$(needed "" '你好ABC123')
printf 'Candidate helper, empty no-hint Android 9 manual send: %s\n' "$result"
[[ "$result" == inserted ]]
ad shell uiautomator dump /data/local/tmp/tvr-focus-test.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-focus-test.xml >"$tmp/ui.xml"
python - "$tmp/ui.xml" <<'PX'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc")=="TV Remote fixture input" and n.get("text")=="你好ABC123" for n in E.parse(sys.argv[1]).iter("node"))
PX
ad shell am start -W -S -n dev.tvremote.probe/.FieldFixture
wait_fixture
result=$(needed "" '中文,TV123!')
printf 'Initial focused insertion: %s\n' "$result"
[[ "$result" == inserted ]]
ad shell uiautomator dump /data/local/tmp/tvr-focus-test.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-focus-test.xml >"$tmp/ui.xml"
python - "$tmp/ui.xml" <<'PY'
import sys, xml.etree.ElementTree as E
nodes=list(E.parse(sys.argv[1]).iter("node"))
assert any(n.get("content-desc")=="TV Remote fixture input" and n.get("text")=="前中文,TV123!后" for n in nodes), "focused value did not match"
print("Android 9 confirmed mixed Unicode insertion preserved surrounding text.")
PY
result=$(needed '中文,TV123!' '你好🙂')
printf 'Expected-suffix replacement: %s\n' "$result"
[[ "$result" == inserted ]]
result=$(submit 'wrong suffix' 'X' | tr -d '\r')
printf 'Unmatched-suffix rejection: %s\n' "$result"
[[ "$result" == not_started ]]
ad shell uiautomator dump /data/local/tmp/tvr-focus-test.xml >/dev/null
ad exec-out cat /data/local/tmp/tvr-focus-test.xml >"$tmp/ui.xml"
python - "$tmp/ui.xml" <<'PY2'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc")=="TV Remote fixture input" and n.get("text")=="前你好🙂后" for n in E.parse(sys.argv[1]).iter("node"))
PY2
# Compare the shipped helper and the candidate against exactly the same Android 9 EditText with hint.
for field_case in probe:emptyWithHint probe:plainPrefilled; do
    delivery_mode=live
    version=${field_case%%:*}
    mode=${field_case#*:}
    probe_path="$tmp/$version.jar"
    ad shell am start -W -S -n dev.tvremote.probe/.FieldFixture --ez "$mode" true
    wait_fixture
    focused=false
    for attempt in {1..6}; do
        ad shell rm -f /data/local/tmp/tvr-focus-test.xml >/dev/null
        if ad shell uiautomator dump /data/local/tmp/tvr-focus-test.xml >/dev/null 2>&1 &&
            ad exec-out cat /data/local/tmp/tvr-focus-test.xml >"$tmp/ui.xml" 2>/dev/null &&
            python - "$tmp/ui.xml" 2>/dev/null <<'PY0'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc")=="TV Remote fixture input" and n.get("text")=="中文" and n.get("focused")=="true" for n in E.parse(sys.argv[1]).iter("node"))
PY0
        then focused=true; break; fi
        sleep 1
    done
    [[ "$focused" == true ]] || { echo "Fixture could not obtain focused initial Chinese value"; exit 1; }
    ad shell input keyevent KEYCODE_MOVE_END
    result=$(needed '文' '')
    printf '%s %s partial deletion: %s\n' "$version" "$mode" "$result"
    [[ "$result" == inserted ]] # partial deletion remains nonempty
    result=$(needed '中' '')
    printf '%s %s final deletion: %s\n' "$version" "$mode" "$result"
    [[ "$result" == inserted ]]
    result=$(needed '' '重新输入🙂')
    printf 'Insert again after final deletion: %s\n' "$result"
    [[ "$result" == inserted ]]
    ad shell uiautomator dump /data/local/tmp/tvr-focus-test.xml >/dev/null
    ad exec-out cat /data/local/tmp/tvr-focus-test.xml >"$tmp/ui.xml"
    python - "$tmp/ui.xml" <<'PY3'
import sys, xml.etree.ElementTree as E
assert any(n.get("content-desc")=="TV Remote fixture input" and n.get("text")=="重新输入🙂" for n in E.parse(sys.argv[1]).iter("node"))
PY3
done
unset probe_path delivery_mode
ad shell am start -W -S -n dev.tvremote.probe/.FieldFixture --ez password true
wait_fixture
for attempt in {1..6}; do
    if ad logcat -d -s 'TvrImeFixture:I' >"$tmp/fixture.log" && grep -Fq 'focused=true password=true' "$tmp/fixture.log"; then break; fi
    sleep 1
done
grep -Fq 'focused=true password=true' "$tmp/fixture.log"
result=''
for attempt in {1..3}; do
    result=$(submit "" '不可写入' | tr -d '\r')
    [[ "$result" == not_started ]] || break
    sleep 1
done
printf 'Password-field result: %s\n' "$result"
[[ "$result" == blocked ]]
echo 'Password field was left alone.'
