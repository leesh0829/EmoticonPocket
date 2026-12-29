const MODIFIER_ORDER = ['Control', 'Alt', 'AltGr', 'Shift', 'Super', 'Command'];
const NAMED_KEYS = new Map([
  'Plus', 'Space', 'Tab', 'Capslock', 'Numlock', 'Scrolllock', 'Backspace', 'Delete', 'Insert',
  'Enter', 'Up', 'Down', 'Left', 'Right', 'Home', 'End', 'PageUp', 'PageDown', 'Escape',
  'VolumeUp', 'VolumeDown', 'VolumeMute', 'MediaNextTrack', 'MediaPreviousTrack', 'MediaStop',
  'MediaPlayPause', 'PrintScreen', 'numdec', 'numadd', 'numsub', 'nummult', 'numdiv',
  ...Array.from({ length: 10 }, (_, index) => `num${index}`),
].map(key => [key.toLowerCase(), key]));
const INVALID = 'Ctrl+Alt+F8처럼 조합을 입력해 주세요. 일반 키는 Ctrl·Alt·Shift·Win 등과 함께 사용하세요.';

function normalizeShortcut(value, platform = process.platform) {
  if (typeof value !== 'string' || !value.trim() || value.length > 128) throw new Error(INVALID);
  let text = value.trim().replace(/\s*\+\s*/g, '+');
  if (text.endsWith('++')) text = `${text.slice(0, -1)}Plus`;
  const modifiers = new Set();
  const keys = [];
  const aliases = {
    ctrl: 'Control', control: 'Control', alt: 'Alt', option: 'Alt', altgr: 'AltGr', shift: 'Shift',
    super: 'Super', meta: 'Super', win: 'Super', windows: 'Super',
    cmd: 'Command', command: 'Command',
    commandorcontrol: platform === 'darwin' ? 'Command' : 'Control',
    cmdorctrl: platform === 'darwin' ? 'Command' : 'Control',
  };
  for (const raw of text.split('+')) {
    const token = raw.replace(/\s+/g, '');
    const lower = token.toLowerCase();
    const modifier = Object.hasOwn(aliases, lower) ? aliases[lower] : null;
    if (modifier) {
      if (modifier === 'Command' && platform !== 'darwin') throw new Error('Windows 키는 Win으로 입력해 주세요. 예: Win+Shift+E');
      modifiers.add(modifier);
      continue;
    }
    const punctuation = token.length === 1 && token.charCodeAt(0) >= 33 && token.charCodeAt(0) <= 126;
    const key = lower === 'return' ? 'Enter' : lower === 'esc' ? 'Escape' : NAMED_KEYS.get(lower)
      || (/^[a-z0-9]$/i.test(token) || /^f(?:[1-9]|1\d|2[0-4])$/i.test(token) ? token.toUpperCase() : null)
      || (punctuation ? token : null);
    if (!key) throw new Error(INVALID);
    keys.push(key);
  }
  if (keys.length !== 1) throw new Error('Ctrl·Alt·Shift·Win 같은 보조 키와 일반 키 하나를 조합해 주세요.');
  if (!modifiers.size && !/^(F(?:[1-9]|1\d|2[0-4])|Media\w+|Volume\w+|PrintScreen)$/.test(keys[0])) throw new Error(INVALID);
  return [...MODIFIER_ORDER.filter(modifier => modifiers.has(modifier)), keys[0]].join('+');
}

function shortcutLabel(accelerator, platform = process.platform) {
  return accelerator.split('+').map(token => token === 'Control' ? 'Ctrl'
    : token === 'Super' ? (platform === 'darwin' ? 'Super' : 'Win') : token === 'Command' ? 'Cmd' : token).join(' + ');
}

module.exports = { normalizeShortcut, shortcutLabel };
