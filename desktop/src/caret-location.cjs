// Defining the ABI is portable; the Win32 library itself is loaded only on Windows.
function createInputType(koffi) {
  const mouse = koffi.struct('PocketMouseInput', {
    dx: 'int32_t', dy: 'int32_t', mouseData: 'uint32_t', dwFlags: 'uint32_t', time: 'uint32_t', dwExtraInfo: 'uintptr_t',
  });
  const keyboard = koffi.struct('PocketKeyboardInput', {
    wVk: 'uint16_t', wScan: 'uint16_t', dwFlags: 'uint32_t', time: 'uint32_t', dwExtraInfo: 'uintptr_t',
  });
  const hardware = koffi.struct('PocketHardwareInput', { uMsg: 'uint32_t', wParamL: 'uint16_t', wParamH: 'uint16_t' });
  return koffi.struct('PocketInput', { type: 'uint32_t', u: koffi.union({ mi: mouse, ki: keyboard, hi: hardware }) });
}

// Win32 is loaded only on Windows. WSL/Linux never loads or executes a Windows binary.
function loadWindowsApi(platform = process.platform) {
  if (platform !== 'win32') return null;
  const koffi = require('koffi');
  const user32 = koffi.load('user32.dll');
  const point = koffi.struct('PocketPoint', { x: 'int32_t', y: 'int32_t' });
  const rect = koffi.struct('PocketRect', { left: 'int32_t', top: 'int32_t', right: 'int32_t', bottom: 'int32_t' });
  const info = koffi.struct('PocketGuiThreadInfo', {
    cbSize: 'uint32_t', flags: 'uint32_t', hwndActive: 'void *', hwndFocus: 'void *',
    hwndCapture: 'void *', hwndMenuOwner: 'void *', hwndMoveSize: 'void *', hwndCaret: 'void *', rcCaret: rect,
  });
  const input = createInputType(koffi);
  const sendInput = user32.func('uint32_t __stdcall SendInput(uint32_t count, PocketInput *events, int size)');
  const thread = user32.func('uint32_t __stdcall GetWindowThreadProcessId(void *window, _Out_ uint32_t *process)');
  return {
    infoSize: koffi.sizeof(info),
    foreground: user32.func('void * __stdcall GetForegroundWindow()'),
    thread,
    guiInfo: user32.func('int __stdcall GetGUIThreadInfo(uint32_t thread, _Inout_ PocketGuiThreadInfo *info)'),
    toScreen: user32.func('int __stdcall ClientToScreen(void *window, _Inout_ PocketPoint *point)'),
    isWindow: user32.func('int __stdcall IsWindow(void *window)'),
    foregroundWindow: user32.func('int __stdcall SetForegroundWindow(void *window)'),
    sameWindow: (left, right) => Boolean(left && right && koffi.address(left) === koffi.address(right)),
    isExternalWindow: window => {
      const owner = [0];
      return Boolean(thread(window, owner) && owner[0] > 0 && owner[0] !== process.pid);
    },
    keyState: user32.func('int16_t __stdcall GetAsyncKeyState(int key)'),
    sendInput: events => sendInput(events.length, events, koffi.sizeof(input)),
  };
}

function createCaretLocator(native) {
  return {
    capture() {
      if (!native) return { target: null, caret: null };
      let target = null;
      try {
        target = native.foreground();
        if (!target) return { target: null, caret: null };
        const thread = native.thread(target, null);
        const info = { cbSize: native.infoSize };
        if (!thread || !native.guiInfo(thread, info) || !info.hwndCaret) return { target, caret: null };
        const rect = info.rcCaret;
        if (!rect || rect.bottom <= rect.top || rect.right < rect.left) return { target, caret: null };
        const start = { x: rect.left, y: rect.top };
        const end = { x: rect.right, y: rect.bottom };
        if (!native.toScreen(info.hwndCaret, start) || !native.toScreen(info.hwndCaret, end)) return { target, caret: null };
        return { target, caret: { x: start.x, y: start.y, width: end.x - start.x, height: end.y - start.y } };
      } catch { return { target, caret: null }; }
    },
    restore(target) {
      try { return Boolean(native && target && native.isWindow(target) && native.foregroundWindow(target)); }
      catch { return false; }
    },
  };
}

module.exports = { loadWindowsApi, createCaretLocator, createInputType };
