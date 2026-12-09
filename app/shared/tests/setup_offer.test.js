// Exercise the real shared banner renderer without an Android TV or a browser.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const test = require('node:test');
const { checklistRows, checklistOpen } = require('../web/js/checklist_rows.js');
const source = fs.readFileSync(path.join(__dirname, '../web/js/auto.js'), 'utf8');
const native = fs.readFileSync(path.join(__dirname, '../../android/src/main/kotlin/dev/tvremote/phone/picker/SetupBanner.kt'), 'utf8');

function panel() {
  const fields = new Map();
  const $ = (id) => {
    if (!fields.has(id)) fields.set(id, { hidden: false, addEventListener() {} });
    return fields.get(id);
  };
  const ctx = vm.createContext({
    $, put: (id, name, value) => { $(id)[name] = value; },
    T: (id, args) => args ? id + ' ' + JSON.stringify(args) : id,
    picking: false, onTvChange() {},
  });
  const start = source.indexOf('let setupBusy =');
  const end = source.indexOf('async function updateAll(', start);
  assert.ok(start >= 0 && end > start);
  vm.runInContext(source.slice(start, end) + '\nthis.render = (r, home) => { homeLatest = home || ""; showSetupUpd(r); };', ctx);
  return { $, render: ctx.render };
}

test('installed TV Setup never surfaces as an unsolicited newer-version banner', () => {
  const { $, render } = panel();
  render({ installed: '0.60.1', latest: '0.60.2' });
  assert.equal($('#setupupd').hidden, true);
});

test('TV Home offer remains independent, even when TV Setup is out of date', () => {
  const { $, render } = panel();
  render({ installed: '0.60.1', latest: '0.60.2' }, '0.61.0');
  assert.equal($('#setupupd').hidden, false);
  assert.match($('#suptitle').textContent, /TV Home 0\.61\.0/);
  assert.doesNotMatch($('#suptitle').textContent, /TV Setup/);
});

test('missing TV Setup and a recent rollback still show their distinct warnings', () => {
  const { $, render } = panel();
  render({ installed: '' });
  assert.equal($('#setupupd').hidden, false);
  assert.equal($('#suptitle').textContent, 'upd.setup_missing');
  render({ installed: '0.60.1', state: 'rolledback', at: Date.now() - 1000, version: '0.60.2', from: '0.60.1' });
  assert.equal($('#setupupd').hidden, false);
  assert.match($('#suptitle').textContent, /auto\.sup_broke/);
});

test('the guided checklist does not surface a TV Setup update automatically', () => {
  const rows = checklistRows({ adb: 'ready', setup: { installed: true, latest: '0.60.2' } });
  assert.equal(rows.find((r) => r.id === 'setup').act, '');
  assert.equal(checklistOpen(rows), false);
});

test('native remote does not fetch or offer a newer TV Setup just to drive the banner', () => {
  assert.doesNotMatch(native, /Release\.newer\(installed, "tv", "tv-setup\.apk"\)/);
  assert.doesNotMatch(native, /listOf\("tv", "TV Setup"/);
  assert.match(native, /if \(old\) "updateSetup\(\)" else "installSetupApk\(\)"/);
});
