// Fork phone UI invariants. Actual layout and focus are still checked on a handset/TV.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const root = path.join(__dirname, '../../android/src/main/kotlin/dev/tvremote/phone/remote');
const read = (name) => fs.readFileSync(path.join(root, name + '.kt'), 'utf8');

test('More is a separate popup with only unpinned shortcuts plus the control-mode chooser', () => {
  const panel = read('QuickPanel');
  const drawer = panel.slice(panel.indexOf('toggle.setOnClickListener'));
  assert.match(drawer, /state\.more\.chunked/);
  assert.doesNotMatch(drawer, /state\.top/);
  assert.match(drawer, /mid_title/);
  assert.match(drawer, /openControlMode\(\)/);
  assert.match(drawer, /setCanceledOnTouchOutside\(true\)/);
});

test('traditional controls sit above both shortcut rows and every pad view', () => {
  const screen = read('RemoteScreen');
  const media = screen.indexOf('controls.addView(cluster');
  const first = screen.indexOf('controls.addView(first');
  const nav = screen.indexOf('lower.addView(remoteRow("nav"');
  assert.ok(media >= 0 && media < first && first < nav);
  for (const pad of ['arrows', 'tpad', 'mpad']) assert.ok(nav < screen.indexOf('lower.addView(' + pad));
  assert.doesNotMatch(screen, /foldedMedia|chips\.addView\(mode/);
});

test('only touchpad vertical swipes reverse the focus keys', () => {
  const screen = read('RemoteScreen');
  const touchpad = screen.split('fun MainActivity.touchpad()')[1].split('fun MainActivity.dpad')[0];
  assert.match(touchpad, /fingerDown\) 19 else 20/);
  assert.match(touchpad, /right\) 22 else 21/);
  assert.match(touchpad, /fingers >= 2\) 4 else 23/);
});

test('dimming uses a 10/90 inline row and a native popup, not Manage', () => {
  const screen = read('RemoteScreen');
  assert.ok(screen.indexOf('lower.addView(dimBar()') > screen.indexOf('lower.addView(mpad'));
  assert.match(read('PhoneRemote'), /"dim" to act \{ openDimPanel\(\) \}/);
  const native = read('DimPanel');
  assert.ok(native.indexOf('addView(inlineValue,') < native.indexOf('addView(inlineSlider,'));
  assert.ok(native.indexOf('addView(inlineSlider,') < native.indexOf('addView(icon,'));
  assert.match(native, /addView\(icon, LayoutParams\(0, a\.dp\(48\), 1f\)\)/);
  assert.match(native, /addView\(inlineSlider, LayoutParams\(0, a\.dp\(48\), 9f\)\)/);
  assert.match(native, /Popup\.Builder/);
  assert.doesNotMatch(native, /managing\.open|dimOpen/);
  assert.match(native, /Dim\.COLORS\.keys/);
  assert.doesNotMatch(native, /body\.addView\(off/);
  assert.match(native, /progress == 0\) it\.copy\(on = false\)/);
  assert.match(native, /BrightnessSlider\(a, slider, value\)/);
  assert.match(native, /inlineValue\.text = percent/);
  assert.doesNotMatch(native.slice(native.indexOf('private fun render')), /it\.slider|it\.value/);
  assert.match(read('BrightnessSlider'), /PanelBrightness\.set/);
  const brightness = read('BrightnessSlider');
  assert.doesNotMatch(brightness, /Dim\.call/);
  assert.match(brightness, /toybox sha256sum/);
  assert.match(brightness, /MessageDigest\.getInstance\("SHA-256"\)/);
  assert.match(brightness, /mitvmiddlewareimpl\.jar/);
  assert.match(brightness, /check\(valid\(tv, g\)\)\s*return tv\.adb\(\)\.shell/);
  assert.match(native, /setOnDismissListener \{ brightness\.reset\(\)/);
  assert.match(native, /setLayerHeight\(layer, a\.dp\(6\)\)/);
});

test('phone keyboard overlays the lower controls and keeps the TV voice box out of that overlay', () => {
  const screen = read('RemoteScreen');
  assert.match(screen, /keyboardLayer.addView\(lower/);
  assert.match(screen, /keyboardLayer.addView\(kbd/);
  assert.doesNotMatch(screen, /controls.addView\(kbd|kbd.addView\(askLine/);
  assert.match(screen, /lower.importantForAccessibility/);
});

test('the air mouse strip speed is persisted and does not change other gestures', () => {
  const air = fs.readFileSync(path.join(root, '../picture/AirMouse.kt'), 'utf8');
  assert.match(air, /getInt\("airStripSpeedPct", 100\)/);
  assert.match(air, /putInt\("airStripSpeedPct", pct\)/);
  assert.match(air, /stripCarry \+= .*scrollPct/);
  assert.doesNotMatch(air, /scrollCarry \+= .*scrollPct/);
  assert.match(air, /strip.addView\(aim,.*Gravity.TOP/);
  assert.match(air, /strip.addView\(speedButton,.*Gravity.BOTTOM/);
  assert.match(air, /strip.addView\(aimOpt,.*Gravity.BOTTOM/);
  assert.match(air, /keyProgressIncrement = 1/);
  assert.match(air, /STRIP_SPEED_MIN = 50/);
  assert.match(air, /STRIP_SPEED_MAX = 200/);
  assert.match(air, /setPositiveButton[^\n]+save\(STRIP_SPEED_MIN \+ bar.progress\)/);
  assert.match(air, /pad.addView\(swap,/);
});

test('air mouse wheel gains 4dp on each side without moving its controls', () => {
  const air = fs.readFileSync(path.join(root, '../picture/AirMouse.kt'), 'utf8');
  assert.match(read('RemoteScreen'), /val mpad = airPad\(\)/);
  assert.match(air, /strip\.setOnTouchListener/);
  assert.match(air, /pad\.addView\(strip, FrameLayout\.LayoutParams\(dp\(56\), -1\)\)/);
  assert.match(air, /strip\.layoutParams.*gravity = side; setMargins\(dp\(4\), dp\(8\), dp\(4\), dp\(8\)\)/);
});
