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

test('media controls are always displayed before all three pad views', () => {
  const screen = read('RemoteScreen');
  const media = screen.indexOf('controls.addView(cluster');
  assert.ok(media > screen.indexOf('controls.addView(remoteRow("nav"'));
  for (const pad of ['arrows', 'tpad', 'mpad']) assert.ok(media < screen.indexOf('controls.addView(' + pad));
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
  assert.ok(screen.indexOf('controls.addView(dimBar()') > screen.indexOf('controls.addView(mpad'));
  assert.match(read('PhoneRemote'), /"dim" to act \{ openDimPanel\(\) \}/);
  const native = read('DimPanel');
  assert.match(native, /addView\(icon, LayoutParams\(0, a\.dp\(48\), 1f\)\)/);
  assert.match(native, /addView\(inlineSlider, LayoutParams\(0, a\.dp\(48\), 9f\)\)/);
  assert.match(native, /Popup\.Builder/);
  assert.doesNotMatch(native, /managing\.open|dimOpen/);
  assert.match(native, /Dim\.COLORS\.keys/);
  assert.match(native, /body\.addView\(off/);
  assert.match(native, /setLayerHeight\(layer, a\.dp\(5\)\)/);
});
