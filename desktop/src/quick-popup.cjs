const { app, BrowserWindow, Menu, Tray, globalShortcut, ipcMain, nativeImage, screen } = require('electron');
const fs = require('node:fs/promises');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const { placePopup, POPUP_SIZE } = require('./popup-position.cjs');
const { loadWindowsApi, createCaretLocator } = require('./caret-location.cjs');
const { normalizeShortcut, shortcutLabel } = require('./shortcut.cjs');
const { createPasteTransfer, transferMessage } = require('./paste-transfer.cjs');

const DEFAULT_SHORTCUT = normalizeShortcut('CommandOrControl+Shift+Space');

class QuickPopup {
  constructor({ library, copy, showLibrary }) {
    this.library = library;
    this.copy = copy;
    this.showLibrary = showLibrary;
    this.accelerator = DEFAULT_SHORTCUT;
    this.registered = false;
    this.shortcutError = '';
    this.target = null;
    this.dragging = false;
    this.positionSource = 'mouse';
    this.disposed = false;
    this.activation = 0;
    this.transferring = false;
    this.settingsFile = path.join(app.getPath('userData'), 'desktop-settings.json');
    let native;
    try { native = loadWindowsApi(); }
    catch { native = null; }
    this.locator = createCaretLocator(native);
    this.pasteTransfer = createPasteTransfer(native);
    this.ready = this.initialize();
  }

  async initialize() {
    try {
      const settings = JSON.parse(await fs.readFile(this.settingsFile, 'utf8'));
      this.accelerator = normalizeShortcut(settings.shortcut);
    } catch (error) {
      if (error.code !== 'ENOENT') this.shortcutError = '단축키 설정을 읽지 못해 기본 단축키를 사용합니다.';
    }
    await this.createWindow();
    this.registerHandlers();
    this.registered = this.registerAccelerator(this.accelerator);
    if (!this.registered) this.shortcutError = '다른 앱이 사용 중이거나 시스템이 예약한 단축키입니다. 단축키 설정에서 변경해 주세요.';
    try {
      this.tray = new Tray(nativeImage.createFromPath(path.join(__dirname, 'icon.png')).resize({ width: 24, height: 24 }));
      this.tray.setToolTip('이모티콘포켓');
      this.tray.on('double-click', () => this.showLibrary());
      this.updateTray();
    } catch { this.tray = null; }
  }

  status() {
    return { accelerator: this.accelerator, shortcutLabel: shortcutLabel(this.accelerator), registered: this.registered, error: this.shortcutError,
      background: Boolean(this.tray), positionSource: this.positionSource, automaticPaste: this.pasteTransfer.available };
  }

  registerAccelerator(accelerator) {
    try { return globalShortcut.register(accelerator, () => this.openFromShortcut()); }
    catch { return false; }
  }

  openFromShortcut() {
    this.toggle().catch(error => {
      if (!this.window.isDestroyed()) this.window.webContents.send('quick:error', error.message);
    });
  }

  updateTray() {
    if (!this.tray) return;
    this.tray.setContextMenu(Menu.buildFromTemplate([
      { label: '이모티콘 팝업 열기', click: () => this.openFromShortcut() },
      { label: '보관함 열기', click: () => this.showLibrary() },
      { type: 'separator' },
      { label: this.registered ? shortcutLabel(this.accelerator) : '단축키 등록 실패 · 보관함에서 변경', enabled: false },
      { label: '종료', click: () => app.quit() },
    ]));
  }

  async setShortcut(accelerator) {
    accelerator = normalizeShortcut(accelerator);
    if (accelerator === this.accelerator && this.registered) return this.status();
    if (this.savingShortcut) throw new Error('단축키 설정을 저장 중입니다. 잠시 후 다시 시도해 주세요.');
    if (!this.registerAccelerator(accelerator)) throw new Error('다른 앱에서 사용 중이거나 시스템이 예약한 조합입니다. 다른 단축키를 입력해 주세요.');
    this.savingShortcut = true;
    try {
      await fs.writeFile(`${this.settingsFile}.tmp`, JSON.stringify({ shortcut: accelerator }), { mode: 0o600 });
      await fs.rename(`${this.settingsFile}.tmp`, this.settingsFile);
    } catch (error) {
      globalShortcut.unregister(accelerator);
      throw new Error('단축키 설정을 저장하지 못했어요.', { cause: error });
    } finally {
      this.savingShortcut = false;
    }
    if (this.registered) globalShortcut.unregister(this.accelerator);
    this.accelerator = accelerator;
    this.registered = true;
    this.shortcutError = '';
    this.updateTray();
    return this.status();
  }

  trusted(event) {
    return !this.window.isDestroyed() && event.sender === this.window.webContents
      && event.senderFrame === this.window.webContents.mainFrame
      && event.senderFrame.url === pathToFileURL(path.join(__dirname, 'popup.html')).href;
  }

  handle(channel, action) {
    ipcMain.handle(channel, async (event, ...args) => {
      if (!this.trusted(event)) return { ok: false, error: '허용되지 않은 요청입니다.' };
      try { return { ok: true, value: await action(...args) }; }
      catch (error) { return { ok: false, error: error.message }; }
    });
  }

  registerHandlers() {
    this.handle('quick:list', () => ({ ...this.library.snapshot(), positionSource: this.positionSource, automaticPaste: this.pasteTransfer.available }));
    this.handle('quick:copy', async id => { await this.copy(id); if (this.window.isVisible()) this.hide(true); });
    this.handle('quick:use', id => this.useSticker(id));
    this.handle('quick:hide', () => this.hide(true));
    this.handle('quick:library', () => { this.hide(false); this.showLibrary(); });
    ipcMain.on('quick:drag', (event, id) => {
      if (!this.trusted(event)) return;
      try {
        const file = this.library.file(id);
        let icon = nativeImage.createFromPath(file);
        if (icon.isEmpty()) icon = nativeImage.createFromPath(path.join(__dirname, 'icon.png'));
        this.dragging = true;
        event.sender.startDrag({ file, icon: icon.resize({ width: 64, height: 64 }) });
      } catch {
        this.dragging = false;
        event.sender.send('quick:error', '끌어놓기를 시작하지 못했어요. 보관함에서 원본 저장 후 첨부해 주세요.');
      }
    });
    ipcMain.on('quick:drag-end', event => {
      if (!this.trusted(event)) return;
      this.dragging = false;
      if (!this.window.isFocused()) this.hide(false);
    });
  }

  async useSticker(id) {
    if (this.transferring) throw new Error('이미지를 붙여넣는 중이에요. 잠시 기다려 주세요.');
    this.transferring = true;
    const activation = this.activation;
    const target = this.target;
    let hidden = false;
    const isCurrent = () => !this.disposed && this.activation === activation && !this.window.isDestroyed()
      && (hidden ? !this.window.isVisible() : this.window.isVisible() && this.target === target);
    try {
      // Await the actual clipboard write before dispatching paste to the original editor.
      await this.copy(id);
      const result = await this.pasteTransfer.deliver(target, {
        isCurrent,
        hide: () => { hidden = true; this.hide(false); },
      });
      if (result.status === 'copied' && hidden && isCurrent()) {
        this.target = target;
        this.window.show();
      }
      return { ...result, message: transferMessage(result) };
    } finally { this.transferring = false; }
  }

  createWindow() {
    this.window = new BrowserWindow({ ...POPUP_SIZE, show: false, frame: false, resizable: false,
      alwaysOnTop: true, skipTaskbar: true, title: '이모티콘 빠른 선택', backgroundColor: '#f5f7f2',
      icon: path.join(__dirname, 'icon.png'),
      webPreferences: { preload: path.join(__dirname, 'quick-preload.cjs'), nodeIntegration: false, contextIsolation: true, sandbox: true } });
    this.window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
    this.window.webContents.on('will-navigate', event => event.preventDefault());
    this.window.webContents.on('will-attach-webview', event => event.preventDefault());
    this.window.on('blur', () => { if (!this.dragging) this.hide(false); });
    this.window.on('focus', () => { this.dragging = false; });
    this.window.on('close', event => {
      if (!this.disposed) { event.preventDefault(); this.hide(true); }
    });
    return this.window.loadFile(path.join(__dirname, 'popup.html'));
  }

  async toggle() {
    if (this.disposed) return;
    if (this.window.isVisible()) { this.hide(true); return; }
    this.activation++;
    const captured = this.locator.capture();
    this.target = captured.target;
    const pointer = screen.getCursorScreenPoint();
    let anchor = { ...pointer, width: 0, height: 0 };
    this.positionSource = 'mouse';
    if (captured.caret) {
      const start = screen.screenToDipPoint({ x: captured.caret.x, y: captured.caret.y });
      const end = screen.screenToDipPoint({ x: captured.caret.x + captured.caret.width, y: captured.caret.y + captured.caret.height });
      anchor = { ...start, width: end.x - start.x, height: end.y - start.y };
      this.positionSource = 'caret';
    }
    const display = screen.getDisplayNearestPoint({ x: Math.round(anchor.x), y: Math.round(anchor.y) });
    this.window.setBounds(placePopup(anchor, display.workArea));
    this.dragging = false;
    this.window.show();
    this.window.webContents.send('quick:opened');
  }

  hide(restore) {
    if (!this.window || this.window.isDestroyed()) return;
    // hide() may synchronously emit blur, which calls hide(false) again.
    const target = this.target;
    this.target = null;
    this.dragging = false;
    this.window.hide();
    if (restore) this.locator.restore(target);
  }

  dispose() {
    this.disposed = true;
    if (this.registered) globalShortcut.unregister(this.accelerator);
    this.registered = false;
    if (this.tray) { this.tray.destroy(); this.tray = null; }
  }
}

module.exports = { QuickPopup, DEFAULT_SHORTCUT };
