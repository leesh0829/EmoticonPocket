const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const os = require('node:os');
const { _electron: electron } = require('playwright');

// Hidden renderers stop animation frames; observe window state in the main process.
async function waitForPopupHidden(app) {
  for (let attempt = 0; attempt < 100; attempt++) {
    const visible = await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()
      .find(window => window.webContents.getURL().endsWith('/popup.html')).isVisible());
    if (!visible) return;
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  assert.fail('quick popup remained visible');
}

async function libraryPage(app) {
  await app.firstWindow();
  for (let attempt = 0; attempt < 200; attempt++) {
    const page = app.windows().find(candidate => candidate.url().endsWith('/index.html'));
    if (page) return page;
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  assert.fail(`library window did not load: ${app.windows().map(page => page.url()).join(', ')}`);
}

test('desktop app imports, previews, searches, copies, exports, drags and persists real images', { timeout: 120000 }, async t => {
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'pocket-app-'));
  const folder = path.join(directory, '테스트 묶음');
  const profile = path.join(directory, 'profile');
  await fs.mkdir(folder);
  await fs.mkdir(profile);
  await fs.writeFile(path.join(profile, 'desktop-settings.json'), JSON.stringify({ shortcut: 'CommandOrControl+Shift+Space' }));
  const icon = path.join(__dirname, '../src/icon.png');
  await fs.copyFile(icon, path.join(folder, '안녕하세요.png'));
  // Two-frame red/green GIF. Original animation bytes must survive import/export.
  const gif = Buffer.concat([
    Buffer.from('47494638396101000100800000ff000000ff00', 'hex'),
    Buffer.from('21ff0b4e45545343415045322e300301000000', 'hex'),
    Buffer.from('21f904000a0000002c0000000001000100000202440100', 'hex'),
    Buffer.from('21f904000a0000002c00000000010001000002024c01003b', 'hex'),
  ]);
  await fs.writeFile(path.join(folder, '움직임.gif'), gif);
  await fs.writeFile(path.join(folder, '손상.png'), 'not a real png');
  let app;
  const errors = [];
  const launch = async () => {
    app = await electron.launch({ args: [path.join(__dirname, '..')],
      env: { ...process.env, CONPOCKET_TEST_DATA: profile }, timeout: 30000 });
    const page = await libraryPage(app);
    page.on('pageerror', error => errors.push(error.message));
    await page.waitForSelector('.empty');
    return page;
  };
  t.after(async () => { if (app) await app.close(); await fs.rm(directory, { recursive: true, force: true }); });
  let page = await launch();
  assert.equal(await page.evaluate(() => typeof window.require), 'undefined');
  assert.equal(await page.evaluate(() => typeof window.process), 'undefined');
  await page.locator('#open-quick').click();
  const popup = app.windows().find(candidate => candidate.url().endsWith('/popup.html'));
  assert.ok(popup, 'quick popup window was created');
  popup.on('pageerror', error => errors.push(error.message));
  await popup.getByText('첫 이모티콘을 담아 보세요', { exact: true }).waitFor();
  assert.equal(await popup.evaluate(() => typeof window.require), 'undefined');
  assert.equal(await popup.evaluate(() => typeof window.process), 'undefined');
  assert.equal(await popup.evaluate(() => typeof window.pocket), 'undefined');
  await popup.locator('#quick-library').click();
  const webp = await page.evaluate(() => {
    const canvas = document.createElement('canvas'); canvas.width = 16; canvas.height = 16;
    const context = canvas.getContext('2d'); context.fillStyle = 'green'; context.fillRect(0, 0, 16, 16);
    return canvas.toDataURL('image/webp').split(',')[1];
  });
  await fs.writeFile(path.join(folder, '웹피.webp'), Buffer.from(webp, 'base64'));
  const jpeg = await app.evaluate(({ nativeImage }, source) => nativeImage.createFromPath(source).toJPEG(90).toString('base64'), icon);
  await fs.writeFile(path.join(folder, '사진.jpg'), Buffer.from(jpeg, 'base64'));
  await app.evaluate(({ dialog }, folder) => { dialog.showOpenDialog = async () => ({ canceled: false, filePaths: [folder] }); }, folder);
  await page.getByRole('button', { name: '폴더로 등록', exact: true }).click();
  await page.waitForSelector('#report-dialog[open]');
  assert.match(await page.locator('#report-summary').innerText(), /4개 등록.*1개 실패/, await page.locator('#report-errors').innerText());
  await page.locator('#report-close').click();
  assert.equal(await page.locator('.sticker-card').count(), 4);
  await page.waitForFunction(() => [...document.querySelectorAll('.sticker-image img')].every(image => image.complete && image.naturalWidth > 0));
  const state = await page.evaluate(() => window.pocket.list());
  const png = state.stickers.find(item => item.mime === 'image/png');
  const animation = state.stickers.find(item => item.mime === 'image/gif');
  const group = state.packs.find(pack => pack.id === png.packId);
  assert.equal(await page.locator(`#pack-tabs [data-pack="${group.id}"]`).getAttribute('aria-selected'), 'true');
  assert.equal(await page.locator(`#pack-tabs [data-pack="${group.id}"] img`).getAttribute('src'), group.coverUrl);
  await page.evaluate(async () => {
    for (let index = 1; index <= 6; index++) await window.pocket.createPack(`추가 그룹 ${index} · 긴 그룹 이름 확인`);
  });
  await page.locator('#choose-pack-cover').click();
  await page.getByRole('button', { name: '움직임 대표 이미지로 선택', exact: true }).click();
  await page.waitForFunction(({ id, url }) => document.querySelector(`#pack-tabs [data-pack="${id}"] img`)?.getAttribute('src') === url,
    { id: group.id, url: animation.url });
  assert.equal((await page.evaluate(() => window.pocket.list())).packs.find(pack => pack.id === group.id).coverStickerId, animation.id);
  assert.equal(await page.locator(`#pack-tabs [data-pack="${group.id}"] img`).getAttribute('src'), animation.url);
  assert.equal(await page.locator('#packs img').first().getAttribute('src'), animation.url);
  await page.getByRole('button', { name: '안녕하세요 미리보기', exact: true }).click();
  await page.locator('#detail-cover').click();
  await page.waitForFunction(() => document.querySelector('#detail-cover').textContent === '현재 대표 이미지');
  assert.equal((await page.evaluate(() => window.pocket.list())).packs.find(pack => pack.id === group.id).coverStickerId, png.id);
  await page.getByRole('button', { name: '미리보기 닫기' }).click();
  await page.locator('#pack-tabs').getByRole('tab', { name: '내 이모티콘', exact: true }).click();
  assert.equal(await page.locator('.sticker-card').count(), 0);
  await page.locator('#pack-tabs').getByRole('tab', { name: group.name, exact: true }).click();
  assert.equal(await page.locator('.sticker-card').count(), 4);

  await page.locator('#search').fill('테스트 묶음');
  assert.equal(await page.locator('.sticker-card').count(), 4);
  await page.locator('#search').fill('없는이름');
  await page.getByRole('heading', { name: '검색 결과가 없어요' }).waitFor();
  await page.locator('#search').fill('안녕');
  assert.equal(await page.locator('.sticker-card').count(), 1);
  await page.getByRole('button', { name: '안녕하세요 즐겨찾기', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('.card-favorite').getAttribute('aria-pressed') === 'true');

  // The same popup refreshes from the library on every open and preserves original files for dragging.
  await page.locator('#open-quick').click();
  await popup.waitForFunction(() => document.querySelectorAll('.quick-sticker').length === 4);
  assert.equal(await popup.locator(`#quick-pack-tabs [data-pack="${group.id}"] img`).getAttribute('src'), png.url);
  assert.equal(await popup.locator('#quick-pack-tabs').evaluate(element => element.scrollWidth > element.clientWidth), true);
  await popup.waitForFunction(() => [...document.querySelectorAll('.quick-sticker img')].every(image => image.complete && image.naturalWidth > 0));
  await popup.locator('#quick-search').fill('안녕');
  assert.equal(await popup.locator('.quick-sticker').count(), 1);
  await popup.locator('#quick-search').fill('없는이름');
  await popup.getByText('조건에 맞는 이모티콘이 없어요', { exact: true }).waitFor();
  await popup.locator('#quick-search').fill('테스트 묶음');
  assert.equal(await popup.locator('.quick-sticker').count(), 4);
  await popup.locator('#quick-favorites').click();
  assert.equal(await popup.locator('.quick-sticker').count(), 1);
  await popup.locator('#quick-favorites').click();
  await popup.locator('#quick-pack-tabs').getByRole('tab', { name: '내 이모티콘', exact: true }).click();
  assert.equal(await popup.locator('.quick-sticker').count(), 0);
  await popup.keyboard.press('End');
  assert.equal(await popup.locator('#quick-pack-tabs').evaluate(element => element.scrollLeft > 0), true);
  await popup.keyboard.press('Home');
  assert.equal(await popup.locator('#quick-pack-tabs [data-pack="all"]').getAttribute('aria-selected'), 'true');
  assert.equal(await popup.locator('.quick-sticker').count(), 4);
  await popup.locator('#quick-pack-tabs').getByRole('tab', { name: group.name, exact: true }).click();
  assert.equal(await popup.locator('#quick-pack-name').innerText(), group.name);
  await popup.locator('#quick-pack-tabs').getByRole('tab', { name: '모든 이모티콘', exact: true }).click();
  await popup.locator('#quick-search').fill('');
  await popup.locator(`[data-id="${animation.id}"]`).click();
  assert.match(await popup.locator('#quick-message').innerText(), /끌어 놓으세요/);
  await assert.rejects(popup.evaluate(id => window.quick.copy(id), animation.id), /GIF/);
  await app.evaluate(({ BrowserWindow }) => {
    BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/popup.html')).webContents.startDrag = item => {
      globalThis.quickDrag = { file: item.file, emptyIcon: item.icon.isEmpty() };
    };
  });
  await popup.locator(`[data-id="${animation.id}"]`).dispatchEvent('dragstart');
  await app.evaluate(() => new Promise(resolve => setImmediate(resolve)));
  const quickDrag = await app.evaluate(() => globalThis.quickDrag);
  assert.equal(quickDrag.emptyIcon, false);
  assert.deepEqual(await fs.readFile(quickDrag.file), gif);
  await popup.locator(`[data-id="${animation.id}"]`).dispatchEvent('dragend');
  await popup.screenshot({ path: path.join(__dirname, '../dist/popup-preview.png') });
  assert.equal(await popup.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true);
  await popup.locator('#quick-search').focus();
  await popup.keyboard.press('ArrowDown');
  assert.equal(await popup.locator('.quick-sticker:focus').count(), 1);
  await popup.locator(`[data-id="${png.id}"]`).click();
  // This popup was opened from the library, so it cannot paste into an external editor.
  // Linux also leaves the Win32 path disabled. The clipboard fallback stays visible.
  await popup.waitForFunction(() => document.querySelector('#quick-message').textContent.includes('이미지는 복사했어요'));
  assert.equal(await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/popup.html')).isVisible()), true);
  assert.deepEqual(await app.evaluate(async ({ clipboard, nativeImage }) => {
    const [item] = await clipboard.read();
    return nativeImage.createFromBuffer(Buffer.from(await (await item.getType('image/png')).arrayBuffer())).getSize();
  }), { width: 512, height: 512 });
  await popup.locator('#quick-close').click();
  await waitForPopupHidden(app);
  assert.equal(await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/popup.html')).isVisible()), false);

  // Shortcut conflicts and failed writes keep the previous working registration.
  await page.locator('#shortcut-settings').click();
  assert.equal(await page.locator('#shortcut-input').inputValue(), 'Ctrl + Shift + Space');
  await page.locator('#shortcut-input').fill('Ctrl+Alt');
  await page.locator('#shortcut-save').click();
  await page.waitForFunction(() => document.querySelector('#shortcut-input').getAttribute('aria-invalid') === 'true');
  assert.equal((await page.evaluate(() => window.pocket.quickStatus())).accelerator, 'Control+Shift+Space');
  assert.equal(await app.evaluate(({ globalShortcut }) => globalShortcut.isRegistered('Control+Shift+Space')), true);
  await app.evaluate(({ globalShortcut }) => { globalShortcut.register('Control+Alt+F8', () => {}); });
  await page.locator('#shortcut-input').fill('ctrl + alt + f8');
  await page.locator('#shortcut-save').click();
  await page.waitForFunction(() => document.querySelector('#toast').textContent.includes('다른 앱에서 사용 중'));
  assert.match(await page.locator('#shortcut-status').innerText(), /기존 단축키는 그대로/);
  assert.equal((await page.evaluate(() => window.pocket.quickStatus())).accelerator, 'Control+Shift+Space');
  await app.evaluate(({ globalShortcut }) => { globalShortcut.unregister('Control+Alt+F8'); });
  await page.locator('#shortcut-save').click();
  await page.waitForFunction(() => document.querySelector('#shortcut-status').textContent.includes('Ctrl + Alt + F8'));
  assert.equal(await page.locator('#shortcut-input').inputValue(), 'Ctrl + Alt + F8');
  assert.deepEqual(await app.evaluate(({ globalShortcut }) => [globalShortcut.isRegistered('Control+Shift+Space'), globalShortcut.isRegistered('Control+Alt+F8')]), [false, true]);
  assert.equal(JSON.parse(await fs.readFile(path.join(profile, 'desktop-settings.json'), 'utf8')).shortcut, 'Control+Alt+F8');
  await fs.mkdir(path.join(profile, 'desktop-settings.json.tmp'));
  assert.equal((await page.evaluate(() => window.pocket.quickShortcut('Alt+Ctrl+F8'))).accelerator, 'Control+Alt+F8');
  await page.locator('#shortcut-input').fill('Ctrl+Alt+F9');
  await page.locator('#shortcut-save').click();
  await page.waitForFunction(() => document.querySelector('#toast').textContent.includes('저장하지 못했어요'));
  assert.equal((await page.evaluate(() => window.pocket.quickStatus())).accelerator, 'Control+Alt+F8');
  assert.equal(await app.evaluate(({ globalShortcut }) => globalShortcut.isRegistered('Control+Alt+F9')), false);
  await fs.rmdir(path.join(profile, 'desktop-settings.json.tmp'));
  await page.locator('#shortcut-input').fill('Ctrl+Alt+F8');
  await page.locator('#shortcut-save').click();
  await page.waitForFunction(() => document.querySelector('#shortcut-input').getAttribute('aria-invalid') === null);
  await page.screenshot({ path: path.join(__dirname, '../dist/shortcut-settings-preview.png') });
  await page.locator('#shortcut-close').click();

  await page.locator('#open-quick').click();
  await popup.keyboard.press('Escape');
  await waitForPopupHidden(app);
  assert.equal(await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/popup.html')).isVisible()), false);

  await page.getByRole('button', { name: '안녕하세요 미리보기', exact: true }).click();
  await page.locator('#detail-copy').click();
  await page.waitForFunction(() => document.querySelector('#content').getAttribute('aria-busy') === 'false');
  assert.match(await page.locator('#toast').textContent(), /복사했어요/);
  assert.deepEqual(await app.evaluate(async ({ clipboard, nativeImage }) => {
    const [item] = await clipboard.read();
    const blob = await item.getType('image/png');
    return nativeImage.createFromBuffer(Buffer.from(await blob.arrayBuffer())).getSize();
  }), { width: 512, height: 512 });

  await page.locator('#detail-rename').click();
  await page.locator('#name-input').fill('<img src=x onerror=alert(1)>');
  await page.locator('#name-form button[type=submit]').click();
  await page.waitForFunction(() => document.querySelector('#detail-title').textContent === '<img src=x onerror=alert(1)>');
  assert.equal(await page.locator('#detail-title img').count(), 0);
  assert.equal((await page.evaluate(() => window.pocket.list())).stickers.find(item => item.id === png.id).sourceName, '안녕하세요.png');
  await page.locator('#detail-rename').click();
  await page.locator('#name-input').fill('반가워요');
  await page.locator('#name-form button[type=submit]').click();
  await page.waitForFunction(() => document.querySelector('#detail-title').textContent === '반가워요');
  await page.getByRole('button', { name: '미리보기 닫기' }).click();
  await page.locator('#search').fill('');

  // Native drag is intercepted at the OS boundary; verify the real original path and bytes.
  await app.evaluate(({ BrowserWindow }) => {
    BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/index.html')).webContents.startDrag = item => { globalThis.pocketDrag = { file: item.file, emptyIcon: item.icon.isEmpty() }; };
  });
  await page.locator(`[data-id="${animation.id}"] .sticker-open`).dispatchEvent('dragstart');
  let drag;
  for (let attempt = 0; attempt < 30; attempt++) {
    drag = await app.evaluate(() => globalThis.pocketDrag);
    if (drag) break;
    await new Promise(resolve => setTimeout(resolve, 50));
  }
  assert.equal(drag.emptyIcon, false);
  assert.equal(path.basename(drag.file), '움직임.gif');
  assert.deepEqual(await fs.readFile(drag.file), gif);

  await page.getByRole('button', { name: '움직임 미리보기', exact: true }).click();
  assert.equal(await page.locator('#detail-copy').isVisible(), false);
  await assert.rejects(page.evaluate(id => window.pocket.copy(id), animation.id), /GIF/);
  const exported = path.join(directory, '내보내기.gif');
  await app.evaluate(({ dialog }, filePath) => { dialog.showSaveDialog = async () => ({ canceled: false, filePath }); }, exported);
  await page.locator('#detail-export').click();
  await page.waitForFunction(() => document.querySelector('#toast').textContent.includes('저장했어요'));
  assert.deepEqual(await fs.readFile(exported), gif);
  await page.getByRole('button', { name: '미리보기 닫기' }).click();
  await page.locator('#import-folder').click();
  await page.waitForSelector('#report-dialog[open]');
  assert.match(await page.locator('#report-summary').innerText(), /0개 등록.*4개 중복/);
  await page.locator('#report-close').click();

  // File selection cancellation and multi-file selection leave the existing pack intact.
  await app.evaluate(({ dialog }) => { dialog.showOpenDialog = async () => ({ canceled: true, filePaths: [] }); });
  await page.locator('#import-files').click();
  await page.waitForFunction(() => document.querySelector('#content').getAttribute('aria-busy') === 'false');
  assert.equal((await page.evaluate(() => window.pocket.list())).stickers.length, 4);
  await app.evaluate(({ dialog }, filePaths) => { dialog.showOpenDialog = async () => ({ canceled: false, filePaths }); },
    [path.join(folder, '안녕하세요.png'), path.join(folder, '움직임.gif')]);
  await page.locator('#import-files').click();
  await page.waitForSelector('#report-dialog[open]');
  assert.match(await page.locator('#report-summary').innerText(), /0개 등록.*2개 중복/);
  await page.locator('#report-close').click();

  // Use a real File object backed by the OS to exercise preload's webUtils boundary.
  await page.evaluate(() => {
    const input = document.createElement('input'); input.type = 'file'; input.id = 'test-drop-file';
    input.hidden = true; document.body.append(input);
  });
  await page.locator('#test-drop-file').setInputFiles(path.join(folder, '안녕하세요.png'));
  await page.evaluate(() => {
    const transfer = new DataTransfer(); transfer.items.add(document.querySelector('#test-drop-file').files[0]);
    document.dispatchEvent(new DragEvent('drop', { dataTransfer: transfer, bubbles: true, cancelable: true }));
    document.querySelector('#test-drop-file').remove();
  });
  await page.waitForSelector('#report-dialog[open]');
  assert.match(await page.locator('#report-summary').innerText(), /0개 등록.*1개 중복/);
  await page.locator('#report-close').click();
  await page.locator('#pin').click();
  await page.waitForFunction(() => document.querySelector('#pin').getAttribute('aria-pressed') === 'true');
  assert.equal(await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/index.html')).isAlwaysOnTop()), true);

  // Resize to the minimum PC window and check for horizontal overflow.
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/index.html')).setSize(720, 520));
  await page.waitForFunction(() => window.innerWidth <= 720);
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true);
  assert.equal(await page.locator('.sidebar').evaluate(element => element.scrollWidth <= element.clientWidth), true);
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/index.html')).setSize(1120, 760));
  await page.waitForFunction(() => window.innerWidth > 1000);
  assert.equal(await page.locator('.sidebar').evaluate(element => element.scrollWidth <= element.clientWidth), true);
  await page.evaluate(() => { document.querySelector('main').scrollTop = 0; document.querySelector('.sidebar').scrollTop = 0; });
  await page.screenshot({ path: path.join(__dirname, '../dist/desktop-preview.png') });
  const status = await page.evaluate(() => window.pocket.quickStatus());
  if (status.background) {
    await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/index.html')).close());
    assert.equal(await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/index.html')).isVisible()), false);
    await page.evaluate(() => window.pocket.openQuick());
    await popup.locator('#quick-library').click();
    assert.equal(await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find(window => window.webContents.getURL().endsWith('/index.html')).isVisible()), true);
  }
  await app.close(); app = null;

  // Reopen with the same data; source folder is removed to prove private copies are used.
  await fs.rm(folder, { recursive: true });
  app = await electron.launch({ args: [path.join(__dirname, '..')], env: { ...process.env, CONPOCKET_TEST_DATA: profile } });
  page = await libraryPage(app);
  page.on('pageerror', error => errors.push(error.message));
  await page.waitForSelector('.sticker-card');
  assert.equal((await page.evaluate(() => window.pocket.quickStatus())).accelerator, 'Control+Alt+F8');
  const restored = await page.evaluate(() => window.pocket.list());
  assert.equal(restored.stickers.length, 4);
  assert.equal(restored.stickers.find(item => item.id === png.id).favorite, true);
  assert.equal(restored.stickers.find(item => item.id === png.id).name, '반가워요');
  assert.equal(restored.packs.find(pack => pack.id === group.id).coverStickerId, png.id);
  assert.equal(await page.locator(`#pack-tabs [data-pack="${group.id}"] img`).getAttribute('src'), png.url);
  await page.getByRole('button', { name: /즐겨찾기/ }).first().click();
  assert.equal(await page.locator('.sticker-card').count(), 1);
  await page.locator('.sticker-open').click();
  await app.evaluate(({ dialog }) => { dialog.showMessageBox = async () => ({ response: 0 }); });
  await page.locator('#detail-delete').click();
  await page.waitForFunction(() => document.querySelector('#content').getAttribute('aria-busy') === 'false');
  assert.equal((await page.evaluate(() => window.pocket.list())).stickers.length, 4);
  await app.evaluate(({ dialog }) => { dialog.showMessageBox = async () => ({ response: 1 }); });
  await page.locator('#detail-delete').click();
  await page.waitForFunction(() => !document.querySelector('#detail-dialog').open);
  assert.equal((await page.evaluate(() => window.pocket.list())).stickers.length, 3);
  const afterDelete = await page.evaluate(() => window.pocket.list());
  const remainingCover = afterDelete.packs.find(pack => pack.id === group.id);
  assert.notEqual(remainingCover.coverStickerId, png.id);
  assert.ok(remainingCover.coverUrl);
  assert.equal(await page.locator(`#pack-tabs [data-pack="${group.id}"] img`).getAttribute('src'), remainingCover.coverUrl);
  await page.locator('#open-quick').click();
  const reopenedPopup = app.windows().find(candidate => candidate.url().endsWith('/popup.html'));
  await reopenedPopup.waitForFunction(() => document.querySelectorAll('.quick-sticker').length === 3);
  assert.equal(await reopenedPopup.locator(`#quick-pack-tabs [data-pack="${group.id}"] img`).getAttribute('src'), remainingCover.coverUrl);
  await reopenedPopup.locator('#quick-library').click();
  assert.deepEqual(errors, []);
});
