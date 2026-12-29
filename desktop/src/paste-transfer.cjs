const { setTimeout: sleep } = require('node:timers/promises');

const VK = { CONTROL: 0x11, V: 0x56, ENTER: 0x0d, SPACE: 0x20, SHIFT: 0x10, ALT: 0x12, LWIN: 0x5b, RWIN: 0x5c };
const HELD_KEYS = Object.values(VK);

function keyboardEvent(key, up = false) {
  return { type: 1, u: { ki: { wVk: key, wScan: 0, dwFlags: up ? 2 : 0, time: 0, dwExtraInfo: 0 } } };
}

function pasteEvents() {
  return [keyboardEvent(VK.CONTROL), keyboardEvent(VK.V), keyboardEvent(VK.V, true), keyboardEvent(VK.CONTROL, true)];
}

function createPasteTransfer(native, { pause = sleep, attempts = 40, interval = 20 } = {}) {
  const available = Boolean(native && ['isWindow', 'isExternalWindow', 'foreground', 'foregroundWindow', 'sameWindow', 'keyState', 'sendInput']
    .every(name => typeof native[name] === 'function'));
  const copied = reason => ({ status: 'copied', reason });
  const cancelled = () => ({ status: 'cancelled', reason: 'selection-changed' });
  const held = () => HELD_KEYS.some(key => (native.keyState(key) & 0x8000) !== 0);
  const releaseInjectedKeys = () => {
    try { native.sendInput([keyboardEvent(VK.V, true), keyboardEvent(VK.CONTROL, true)]); }
    catch { /* Do not retry paste or introduce any additional key presses. */ }
  };

  return {
    available,
    async deliver(target, { isCurrent = () => true, hide = () => {} } = {}) {
      if (!isCurrent()) return cancelled();
      if (!available) return copied('unsupported');
      let injectionStarted = false;
      try {
        if (!target || !native.isWindow(target) || !native.isExternalWindow(target)) return copied('no-target');
        // Let the user's shortcut and selection keys go up before restoring the editor.
        let ready = false;
        for (let index = 0; index < attempts; index++) {
          if (!isCurrent()) return cancelled();
          if (!held()) { ready = true; break; }
          await pause(interval);
        }
        if (!ready) return copied('keys-held');
        if (!isCurrent() || !native.isWindow(target)) return cancelled();
        const popup = native.foreground();
        hide();
        if (!isCurrent()) return cancelled();
        // Hiding the popup can briefly activate another window before the editor's
        // input queue processes SetForegroundWindow. Allow that known transition.
        const afterHide = native.foreground();
        const restored = native.foregroundWindow(target);
        let focused = false;
        for (let index = 0; index < attempts; index++) {
          if (!isCurrent() || !native.isWindow(target)) return cancelled();
          const foreground = native.foreground();
          if (native.sameWindow(foreground, target)) { focused = true; break; }
          // A different application became active. Do not send keys into it or take focus back.
          if (foreground && !native.sameWindow(foreground, popup) && !native.sameWindow(foreground, afterHide)) return cancelled();
          if (!restored) break;
          await pause(interval);
        }
        if (!focused) return copied('focus-failed');
        if (!isCurrent() || !native.sameWindow(native.foreground(), target)) return cancelled();
        if (held()) return copied('keys-held');
        injectionStarted = true;
        const count = native.sendInput(pasteEvents());
        if (count === 4) return { status: 'paste-requested' };
        if (count > 0) releaseInjectedKeys();
        return copied(count > 0 ? 'partial-input' : 'input-blocked');
      } catch {
        if (injectionStarted) releaseInjectedKeys();
        return copied('native-error');
      }
    },
  };
}

function transferMessage(result) {
  if (result.status === 'paste-requested') return '입력창에 붙여넣기를 요청했어요. 첨부된 이미지를 확인한 뒤 직접 전송하세요.';
  if (result.status === 'cancelled') return '이미지는 복사했어요. 입력창을 선택한 뒤 Ctrl+V로 붙여넣으세요.';
  if (result.reason === 'no-target') return '이미지는 복사했어요. 채팅 입력란을 클릭하고 단축키로 팝업을 열면 선택한 이미지를 바로 붙여넣을 수 있어요.';
  if (result.reason === 'keys-held') return '이미지는 복사했어요. 누르고 있는 키를 뗀 뒤 다시 선택하거나 입력창에서 Ctrl+V로 붙여넣으세요.';
  if (result.reason === 'partial-input') return '입력이 일부만 처리됐어요. 채팅창의 첨부 상태를 먼저 확인해 주세요. 이미지는 복사되어 있어요.';
  return '이미지는 복사했어요. 자동 붙여넣기를 완료하지 못해 채팅 입력란에서 Ctrl+V로 붙여넣어 주세요.';
}

module.exports = { createPasteTransfer, pasteEvents, transferMessage, VK };
