const { test } = require('node:test');
const assert = require('node:assert/strict');
const { createPasteTransfer, pasteEvents, VK } = require('../src/paste-transfer.cjs');
const { createInputType } = require('../src/caret-location.cjs');
const { QuickPopup } = require('../src/quick-popup.cjs');

function fixture(overrides = {}, options = {}) {
  const state = { foreground: 'popup', calls: [], inputs: [] };
  const native = {
    isWindow: target => target === 'editor',
    isExternalWindow: target => target === 'editor',
    foreground: () => state.foreground,
    foregroundWindow: target => { state.calls.push('restore'); state.foreground = target; return 1; },
    sameWindow: (left, right) => left === right,
    keyState: () => 0,
    sendInput: events => { state.calls.push('input'); state.inputs.push(events); return events.length; },
    ...overrides,
  };
  const transfer = createPasteTransfer(native, { pause: async () => {}, attempts: 3, ...options });
  return { state, native, transfer };
}

test('Windows INPUT ABI includes the full union and uses the correct pointer alignment', () => {
  // Only Linux-native Koffi type metadata is used here; user32.dll is never loaded.
  const koffi = require('koffi');
  const input = createInputType(koffi);
  assert.equal(koffi.sizeof(input), koffi.sizeof('void *') === 8 ? 40 : 28);
});

test('automatic paste emits only Ctrl down, V down, V up and Ctrl up, never Enter', async () => {
  const { state, transfer } = fixture();
  const result = await transfer.deliver('editor', { hide: () => state.calls.push('hide') });
  assert.equal(result.status, 'paste-requested');
  assert.deepEqual(state.calls, ['hide', 'restore', 'input']);
  assert.deepEqual(state.inputs[0].map(event => [event.type, event.u.ki.wVk, event.u.ki.dwFlags]), [
    [1, VK.CONTROL, 0], [1, VK.V, 0], [1, VK.V, 2], [1, VK.CONTROL, 2],
  ]);
  assert.ok(state.inputs[0].every(event => event.u.ki.wVk !== VK.ENTER));
});

test('missing native support, own-app targets and closed windows keep a manual copy without sending keys', async () => {
  assert.deepEqual(await createPasteTransfer(null).deliver('editor'), { status: 'copied', reason: 'unsupported' });
  for (const [target, overrides] of [[null, {}], ['editor', { isWindow: () => 0 }], ['editor', { isExternalWindow: () => false }]]) {
    const { state, transfer } = fixture(overrides);
    assert.deepEqual(await transfer.deliver(target), { status: 'copied', reason: 'no-target' });
    assert.deepEqual(state.calls, []);
  }
});

test('shortcut and selection keys must be released before the original editor is restored', async () => {
  let down = true;
  const { state, transfer } = fixture({ keyState: key => down && key === VK.ENTER ? -32768 : 0 }, {
    pause: async () => { state.calls.push('release-wait'); down = false; },
  });
  assert.equal((await transfer.deliver('editor', { hide: () => state.calls.push('hide') })).status, 'paste-requested');
  assert.deepEqual(state.calls, ['release-wait', 'hide', 'restore', 'input']);
  const stuck = fixture({ keyState: key => key === VK.ALT ? 0x8000 : 0 });
  assert.equal((await stuck.transfer.deliver('editor')).reason, 'keys-held');
  assert.deepEqual(stuck.state.calls, []);
  const released = fixture({ keyState: () => 1 });
  assert.equal((await released.transfer.deliver('editor')).status, 'paste-requested');
});

test('focus restoration is checked by window identity and waits for asynchronous activation', async () => {
  const pending = fixture({ foregroundWindow: () => 1 }, { pause: async () => { pending.state.foreground = 'editor'; } });
  assert.equal((await pending.transfer.deliver('editor')).status, 'paste-requested');
  const identity = fixture({
    foreground: () => ({ handle: 42 }),
    isWindow: () => true,
    isExternalWindow: () => true,
    foregroundWindow: () => 1,
    sameWindow: (left, right) => left?.handle === right?.handle,
  });
  assert.equal((await identity.transfer.deliver({ handle: 42 })).status, 'paste-requested');
});

test('denied focus and switching to a different application never dispatch paste', async () => {
  const denied = fixture({ foregroundWindow: () => 0 });
  assert.equal((await denied.transfer.deliver('editor')).reason, 'focus-failed');
  assert.deepEqual(denied.state.inputs, []);
  const switched = fixture({ foregroundWindow: () => { switched.state.foreground = 'other-app'; return 1; } });
  assert.equal((await switched.transfer.deliver('editor')).status, 'cancelled');
  assert.deepEqual(switched.state.inputs, []);
  const modified = fixture({ foregroundWindow: () => { modified.state.foreground = 'editor'; modified.native.keyState = () => -32768; return 1; } });
  assert.equal((await modified.transfer.deliver('editor')).reason, 'keys-held');
  assert.deepEqual(modified.state.inputs, []);
});

test('the temporary window activated by hiding the popup cannot receive paste', async () => {
  const transition = fixture({ foregroundWindow: () => 1 }, { pause: async () => { transition.state.foreground = 'editor'; } });
  const result = await transition.transfer.deliver('editor', { hide: () => { transition.state.foreground = 'previous-window'; } });
  assert.equal(result.status, 'paste-requested');
  assert.equal(transition.state.foreground, 'editor');
  assert.equal(transition.state.inputs.length, 1);
});

test('cancelling a pending selection stops the transfer before restoring focus', async () => {
  let current = true;
  const { state, transfer } = fixture({ keyState: () => -32768 }, { pause: async () => { current = false; } });
  assert.equal((await transfer.deliver('editor', { isCurrent: () => current })).status, 'cancelled');
  assert.deepEqual(state.calls, []);
});

test('blocked input does not retry paste, and partial input only releases the injected keys', async () => {
  for (const count of [0, 1, 2, 3]) {
    const { state, transfer } = fixture({ sendInput: events => { state.inputs.push(events); return count; } });
    const result = await transfer.deliver('editor');
    assert.equal(result.reason, count ? 'partial-input' : 'input-blocked');
    assert.equal(state.inputs.length, count ? 2 : 1);
    if (count) assert.deepEqual(state.inputs[1].map(event => [event.u.ki.wVk, event.u.ki.dwFlags]), [[VK.V, 2], [VK.CONTROL, 2]]);
    assert.deepEqual(state.inputs[0], pasteEvents());
  }
  const failing = fixture({ sendInput: events => {
    failing.state.inputs.push(events);
    if (failing.state.inputs.length === 1) throw new Error('native call failed');
    return events.length;
  } });
  assert.equal((await failing.transfer.deliver('editor')).reason, 'native-error');
  assert.ok(failing.state.inputs[1].every(event => event.u.ki.dwFlags === 2));
});

function popupFixture(copy, transfer) {
  const popup = {
    target: 'editor', activation: 1, disposed: false, transferring: false, visible: true,
    copy, pasteTransfer: transfer, locator: { restore: () => assert.fail('transfer must control focus restoration') },
    hide: QuickPopup.prototype.hide,
    window: {
      isDestroyed: () => false,
      isVisible: () => popup.visible,
      hide: () => { popup.visible = false; },
      show: () => { popup.visible = true; },
    },
  };
  return popup;
}

test('popup waits for clipboard completion and guards against duplicate attachment requests', async () => {
  let finish;
  const copied = new Promise(resolve => { finish = resolve; });
  const { state, transfer } = fixture();
  const popup = popupFixture(async () => { state.calls.push('copy-start'); await copied; state.calls.push('copy-complete'); }, transfer);
  const work = QuickPopup.prototype.useSticker.call(popup, 'png-id');
  assert.deepEqual(state.calls, ['copy-start']);
  assert.equal(popup.visible, true);
  await assert.rejects(QuickPopup.prototype.useSticker.call(popup, 'png-id'), /붙여넣는 중/);
  finish();
  assert.equal((await work).status, 'paste-requested');
  assert.deepEqual(state.calls, ['copy-start', 'copy-complete', 'restore', 'input']);
  assert.equal(popup.visible, false);
  assert.equal(popup.transferring, false);
});

test('new popup activations and outside clicks cancel delayed clipboard transfers', async () => {
  for (const change of [popup => { popup.activation++; }, popup => { popup.visible = false; }]) {
    let finish;
    const copied = new Promise(resolve => { finish = resolve; });
    const { state, transfer } = fixture();
    const popup = popupFixture(() => copied, transfer);
    const work = QuickPopup.prototype.useSticker.call(popup, 'png-id');
    change(popup);
    finish();
    assert.equal((await work).status, 'cancelled');
    assert.deepEqual(state.calls, []);
  }
});

test('manual fallback remains visible, and clipboard failure leaves the popup available', async () => {
  const manual = popupFixture(async () => {}, createPasteTransfer(null));
  assert.equal((await QuickPopup.prototype.useSticker.call(manual, 'png-id')).status, 'copied');
  assert.equal(manual.visible, true);
  const denied = fixture({ foregroundWindow: () => 0 });
  const fallback = popupFixture(async () => {}, denied.transfer);
  assert.equal((await QuickPopup.prototype.useSticker.call(fallback, 'png-id')).reason, 'focus-failed');
  assert.equal(fallback.visible, true);
  const failure = popupFixture(async () => { throw new Error('clipboard unavailable'); }, denied.transfer);
  await assert.rejects(QuickPopup.prototype.useSticker.call(failure, 'png-id'), /clipboard unavailable/);
  assert.equal(failure.visible, true);
  assert.equal(failure.transferring, false);
});
