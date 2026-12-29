const { test } = require('node:test');
const assert = require('node:assert/strict');
const { placePopup } = require('../src/popup-position.cjs');
const { createCaretLocator, loadWindowsApi } = require('../src/caret-location.cjs');
const { QuickPopup } = require('../src/quick-popup.cjs');
const { normalizeShortcut, shortcutLabel } = require('../src/shortcut.cjs');

test('custom shortcuts accept letters, digits, function keys, Windows keys and named keys', () => {
  const cases = [
    [' ctrl + alt + f8 ', 'Control+Alt+F8'],
    ['shift+WIN+e', 'Shift+Super+E'],
    ['Control+Ctrl+Alt+k', 'Control+Alt+K'],
    ['f24', 'F24'],
    ['Ctrl+Shift+9', 'Control+Shift+9'],
    ['Alt+Page Up', 'Alt+PageUp'],
    ['Ctrl+Esc', 'Control+Escape'],
    ['Ctrl+Return', 'Control+Enter'],
    ['ctrl++', 'Control+Plus'],
    ['Alt+numadd', 'Alt+numadd'],
    ['Ctrl+,', 'Control+,'],
    ['MediaPlayPause', 'MediaPlayPause'],
  ];
  for (const [input, expected] of cases) assert.equal(normalizeShortcut(input, 'win32'), expected, input);
});

test('legacy preset strings normalize to the same registration as their custom aliases', () => {
  assert.equal(normalizeShortcut('CommandOrControl+Shift+Space', 'win32'), 'Control+Shift+Space');
  assert.equal(normalizeShortcut('CmdOrCtrl+Alt+E', 'linux'), 'Control+Alt+E');
  assert.equal(normalizeShortcut('CommandOrControl+Shift+Space', 'darwin'), 'Shift+Command+Space');
});

test('malformed shortcuts and unmodified typing keys are rejected before registration', () => {
  for (const value of [null, 42, {}, [], '', ' ', 'Ctrl+Alt', 'Ctrl+A+B', 'Ctrl+', 'Ctrl+++', 'F25', 'A', 'Space', 'Ctrl+한', 'Ctrl+UnknownKey', 'Ctrl+__proto__', 'a'.repeat(129)]) {
    assert.throws(() => normalizeShortcut(value, 'win32'), Error, JSON.stringify(value));
  }
  assert.throws(() => normalizeShortcut('Command+K', 'win32'), /Win/);
});

test('display labels can be edited and saved without changing their effective registration', () => {
  assert.equal(shortcutLabel('Control+Alt+F8', 'win32'), 'Ctrl + Alt + F8');
  assert.equal(shortcutLabel('Shift+Super+E', 'win32'), 'Shift + Win + E');
  for (const platform of ['win32', 'darwin', 'linux']) {
    for (const input of ['Ctrl+Alt+F8', 'Win+Shift+E', 'Ctrl+Plus', 'CmdOrCtrl+Shift+Space']) {
      const normalized = normalizeShortcut(input, platform);
      assert.equal(normalizeShortcut(shortcutLabel(normalized, platform), platform), normalized);
    }
  }
});

test('popup stays inside each display work area, including negative origins and small screens', () => {
  const cases = [
    { area: { x: 0, y: 0, width: 1920, height: 1040 }, anchor: { x: 300, y: 400, width: 0, height: 20 }, expected: { x: 300, y: 428, width: 392, height: 520 } },
    { area: { x: 0, y: 0, width: 1920, height: 1040 }, anchor: { x: 1900, y: 1000, width: 1, height: 20 }, expected: { x: 1520, y: 472, width: 392, height: 520 } },
    { area: { x: -1280, y: -100, width: 1280, height: 1024 }, anchor: { x: -1300, y: -200, width: 0, height: 10 }, expected: { x: -1272, y: -92, width: 392, height: 520 } },
    { area: { x: 40, y: 60, width: 320, height: 240 }, anchor: { x: 100, y: 100, width: 0, height: 0 }, expected: { x: 48, y: 68, width: 304, height: 224 } },
    { area: { x: -1, y: -1, width: 1, height: 1 }, anchor: { x: 0, y: 0, width: 0, height: 0 }, expected: { x: -1, y: -1, width: 1, height: 1 } },
  ];
  for (const { area, anchor, expected } of cases) assert.deepEqual(placePopup(anchor, area), expected);
});

test('Linux caret locator never loads Win32 and safely uses the pointer fallback', () => {
  assert.equal(loadWindowsApi('linux'), null);
  const locator = createCaretLocator(null);
  assert.deepEqual(locator.capture(), { target: null, caret: null });
  assert.equal(locator.restore(1), false);
});

function fakeNative(overrides = {}) {
  return {
    infoSize: 72,
    foreground: () => 'editor',
    thread: () => 123,
    guiInfo: (_thread, info) => {
      assert.equal(info.cbSize, 72);
      Object.assign(info, { hwndCaret: 'editor-child', rcCaret: { left: 10, top: 20, right: 10, bottom: 40 } });
      return 1;
    },
    toScreen: (handle, point) => {
      assert.equal(handle, 'editor-child');
      point.x += 100; point.y += 200;
      return 1;
    },
    isWindow: target => target === 'editor',
    foregroundWindow: target => Number(target === 'editor'),
    ...overrides,
  };
}

test('caret coordinates use the caret child window and accept zero-width text cursors', () => {
  const locator = createCaretLocator(fakeNative());
  assert.deepEqual(locator.capture(), { target: 'editor', caret: { x: 110, y: 220, width: 0, height: 20 } });
  assert.equal(locator.restore('editor'), true);
  assert.equal(locator.restore('closed-window'), false);
  assert.equal(locator.restore(null), false);
});

test('unavailable caret information and native errors preserve a safe foreground target', () => {
  for (const overrides of [
    { thread: () => 0 },
    { guiInfo: () => 0 },
    { guiInfo: (_thread, info) => { info.hwndCaret = null; return 1; } },
    { toScreen: () => 0 },
    { toScreen: () => { throw new Error('window closed'); } },
    { guiInfo: (_thread, info) => { Object.assign(info, { hwndCaret: 1, rcCaret: { left: 0, right: 1, top: 10, bottom: 0 } }); return 1; } },
  ]) {
    assert.deepEqual(createCaretLocator(fakeNative(overrides)).capture(), { target: 'editor', caret: null });
  }
  assert.deepEqual(createCaretLocator(fakeNative({ foreground: () => null })).capture(), { target: null, caret: null });
  assert.deepEqual(createCaretLocator(fakeNative({ foreground: () => { throw new Error('unavailable'); } })).capture(), { target: null, caret: null });
  assert.equal(createCaretLocator(fakeNative({ foregroundWindow: () => { throw new Error('denied'); } })).restore('editor'), false);
});

test('hiding keeps the saved target through synchronous blur and restores focus exactly once', () => {
  const restored = [];
  let visible = true;
  const popup = {
    target: 'original-editor', dragging: true,
    locator: { restore: target => { restored.push(target); } },
    window: {
      isDestroyed: () => false,
      hide: () => { if (visible) { visible = false; popup.hide(false); } },
    },
    hide: QuickPopup.prototype.hide,
  };
  popup.hide(true);
  assert.deepEqual(restored, ['original-editor']);
  assert.equal(popup.target, null);
  assert.equal(popup.dragging, false);
  restored.length = 0;
  visible = true;
  popup.target = 'another-editor';
  popup.hide(false);
  assert.deepEqual(restored, []);
});
