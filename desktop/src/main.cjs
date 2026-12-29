const { app, BrowserWindow, Menu, ClipboardItem, clipboard, dialog, ipcMain, nativeImage, protocol } = require('electron');
const fs = require('node:fs/promises');
const path = require('node:path');
const { pathToFileURL } = require('node:url');
const { Library, mimeOf } = require('./library.cjs');
const { QuickPopup } = require('./quick-popup.cjs');

protocol.registerSchemesAsPrivileged([{ scheme: 'pocket-image', privileges: { standard: true, secure: true } }]);
app.setName('EmoticonPocket');
app.setPath('userData', path.join(app.getPath('appData'), 'EmoticonPocket'));
// Keep test runs isolated from the user's library. Packaged apps ignore this override.
if (!app.isPackaged && process.env.CONPOCKET_TEST_DATA) app.setPath('userData', process.env.CONPOCKET_TEST_DATA);
const pageUrl = pathToFileURL(path.join(__dirname, 'index.html')).href;
let window;
let library;
let quickPopup;
let quitting = false;
const persistence = require('../windows-update/persistence.cjs').persistenceBarrier(async () => { await library.queue; });

function showLibrary() {
  if (!window) createWindow();
  quickPopup?.hide(false);
  if (window.isMinimized()) window.restore();
  window.show();
  window.focus();
}

async function copySticker(id) {
  const item = library.sticker(id);
  if (item.mime === 'image/gif' || item.mime === 'image/webp') {
    throw new Error('GIF·WebP는 움직임 보존을 위해 채팅창에 끌어 놓거나 원본 저장 후 첨부해 주세요.');
  }
  const image = nativeImage.createFromPath(library.file(id));
  if (image.isEmpty()) throw new Error('이미지 파일을 읽을 수 없어요.');
  await clipboard.write([new ClipboardItem({
    'image/png': new Blob([new Uint8Array(image.toPNG())], { type: 'image/png' }),
  })]);
}

function trusted(event) {
  return window && event.sender === window.webContents && event.senderFrame === window.webContents.mainFrame
    && event.senderFrame.url === pageUrl;
}

function handle(name, action) {
  ipcMain.handle(name, async (event, ...args) => {
    if (!trusted(event)) return { ok: false, error: '허용되지 않은 요청이에요.' };
    try { return { ok: true, value: await persistence.run(() => action(...args)) }; }
    catch (error) { return { ok: false, error: error.message }; }
  });
}

function registerActions() {
  handle('library:list', () => library.snapshot());
  handle('library:files', async packId => {
    library.pack(packId);
    const choice = await dialog.showOpenDialog(window, { title: '이모티콘 등록', properties: ['openFile', 'multiSelections'],
      filters: [{ name: '이미지 · GIF', extensions: ['png', 'gif', 'webp', 'jpg', 'jpeg'] }] });
    return choice.canceled ? null : library.importFiles(choice.filePaths, packId);
  });
  handle('library:folder', async () => {
    const choice = await dialog.showOpenDialog(window, { title: '이모티콘 폴더 선택', properties: ['openDirectory'] });
    return choice.canceled ? null : library.importFolder(choice.filePaths[0]);
  });
  handle('library:drop', async (files, packId) => {
    if (!Array.isArray(files) || files.length > 1000 || files.some(file => typeof file !== 'string' || !path.isAbsolute(file))) {
      throw new Error('올바른 이미지 파일 또는 폴더를 놓아 주세요.');
    }
    if (files.length === 1 && (await fs.lstat(files[0])).isDirectory()) return library.importFolder(files[0]);
    return library.importFiles(files, packId);
  });
  handle('pack:create', name => library.createPack(name));
  handle('pack:rename', (id, name) => library.renamePack(id, name));
  handle('pack:cover', (packId, stickerId) => library.setPackCover(packId, stickerId));
  handle('sticker:rename', (id, name) => library.renameSticker(id, name));
  handle('sticker:favorite', id => library.toggleFavorite(id));
  handle('sticker:delete', async id => {
    const item = library.sticker(id);
    const choice = await dialog.showMessageBox(window, { type: 'warning', title: '이모티콘 삭제',
      message: `‘${item.name}’을 보관함에서 삭제할까요?`, detail: '등록 전 원본 파일은 삭제하지 않습니다.',
      buttons: ['취소', '삭제'], defaultId: 0, cancelId: 0, noLink: true });
    if (choice.response !== 1) return false;
    await library.deleteSticker(id);
    return true;
  });
  handle('sticker:copy', copySticker);
  handle('quick:status', async () => { await quickPopup.ready; return quickPopup.status(); });
  handle('quick:shortcut', async accelerator => { await quickPopup.ready; return quickPopup.setShortcut(accelerator); });
  handle('quick:open', async () => { await quickPopup.ready; await quickPopup.toggle(); });
  handle('app:quit', () => { app.quit(); });
  handle('sticker:export', async id => {
    const item = library.sticker(id);
    const choice = await dialog.showSaveDialog(window, { title: '원본 이미지 저장',
      defaultPath: path.join(app.getPath('downloads'), item.sourceName),
      filters: [{ name: '원본 이미지', extensions: [path.extname(item.sourceName).slice(1)] }] });
    if (choice.canceled || !choice.filePath) return false;
    // Do not allow an export to overwrite an internal library file.
    const relative = path.relative(library.directory, path.resolve(choice.filePath));
    if (!relative.startsWith(`..${path.sep}`) && relative !== '..' && !path.isAbsolute(relative)) {
      throw new Error('보관함 데이터 폴더 밖에 저장해 주세요.');
    }
    await fs.copyFile(library.file(id), choice.filePath);
    return true;
  });
  handle('window:pin', value => {
    window.setAlwaysOnTop(Boolean(value));
    return window.isAlwaysOnTop();
  });
  ipcMain.on('sticker:drag', (event, id) => {
    if (!trusted(event)) return;
    try {
      const file = library.file(id);
      let icon = nativeImage.createFromPath(file);
      if (icon.isEmpty()) icon = nativeImage.createFromPath(path.join(__dirname, 'icon.png'));
      event.sender.startDrag({ file, icon: icon.resize({ width: 64, height: 64, quality: 'good' }) });
    } catch (error) {
      event.sender.send('drag:error', '이미지를 끌어 놓지 못했어요. 원본 저장 후 첨부해 주세요.');
    }
  });
}

function createWindow() {
  window = new BrowserWindow({ width: 1120, height: 760, minWidth: 720, minHeight: 520,
    title: '이모티콘포켓 PC', backgroundColor: '#f5f7f2', icon: path.join(__dirname, 'icon.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.cjs'), nodeIntegration: false, contextIsolation: true, sandbox: true } });
  window.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  window.webContents.on('will-navigate', event => event.preventDefault());
  window.webContents.on('will-attach-webview', event => event.preventDefault());
  window.loadFile(path.join(__dirname, 'index.html'));
  window.on('close', event => {
    if (quitting) return;
    event.preventDefault();
    if (quickPopup?.tray) window.hide();
    else app.quit();
  });
  window.on('closed', () => { window = null; });
}

if (!app.requestSingleInstanceLock()) app.quit();
else {
  app.on('second-instance', showLibrary);
  app.whenReady().then(async () => {
    Menu.setApplicationMenu(null);
    library = new Library(path.join(app.getPath('userData'), 'library'), async bytes => {
      // Chromium decodes animated GIF/WebP; NativeImage only reliably reads PNG/JPEG.
      // The script contains only a generated MIME and base64 value, never a filename.
      const source = `data:${mimeOf(bytes)};base64,${bytes.toString('base64')}`;
      return window.webContents.executeJavaScript(`(async () => {
        const image = new Image();
        image.src = ${JSON.stringify(source)};
        try {
          await image.decode();
          return { width: image.naturalWidth, height: image.naturalHeight };
        } catch { return null; }
      })()`);
    });
    await library.init();
    protocol.handle('pocket-image', async request => {
      try {
        const url = new URL(request.url);
        if (url.host !== 'library' || request.method !== 'GET') return new Response(null, { status: 404 });
        const id = url.pathname.slice(1);
        const item = library.sticker(id);
        return new Response(await fs.readFile(library.file(id)), {
          headers: { 'content-type': item.mime, 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' },
        });
      } catch { return new Response(null, { status: 404 }); }
    });
    registerActions();
    createWindow();
    require('../windows-update/client.cjs').installUpdates({ app, dialog, Menu, BrowserWindow }, { ...require('../windows-update/config.json'), beforeInstall: signal => persistence.prepare(signal), installAborted: () => persistence.reopen() });
    quickPopup = new QuickPopup({ library, copy: copySticker, showLibrary });
    await quickPopup.ready;
    app.on('activate', showLibrary);
  }).catch(error => {
    dialog.showErrorBox('이모티콘포켓을 열지 못했어요', error.message);
    app.exit(1);
  });
}
app.on('before-quit', () => { quitting = true; quickPopup?.dispose(); });
app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });
