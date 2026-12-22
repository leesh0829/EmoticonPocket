const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const path = require('node:path');
const os = require('node:os');
const { _electron: electron } = require('playwright');

test('desktop app imports, previews, searches, copies, exports, drags and persists real images', { timeout: 120000 }, async t => {
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'pocket-app-'));
  const folder = path.join(directory, '테스트 묶음');
  const profile = path.join(directory, 'profile');
  await fs.mkdir(folder);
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
    const page = await app.firstWindow();
    page.on('pageerror', error => errors.push(error.message));
    await page.waitForSelector('.empty');
    return page;
  };
  t.after(async () => { if (app) await app.close(); await fs.rm(directory, { recursive: true, force: true }); });
  let page = await launch();
  assert.equal(await page.evaluate(() => typeof window.require), 'undefined');
  assert.equal(await page.evaluate(() => typeof window.process), 'undefined');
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

  await page.locator('#search').fill('테스트 묶음');
  assert.equal(await page.locator('.sticker-card').count(), 4);
  await page.locator('#search').fill('없는이름');
  await page.getByRole('heading', { name: '검색 결과가 없어요' }).waitFor();
  await page.locator('#search').fill('안녕');
  assert.equal(await page.locator('.sticker-card').count(), 1);
  await page.getByRole('button', { name: '안녕하세요 즐겨찾기', exact: true }).click();
  await page.waitForFunction(() => document.querySelector('.card-favorite').getAttribute('aria-pressed') === 'true');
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
    BrowserWindow.getAllWindows()[0].webContents.startDrag = item => { globalThis.pocketDrag = { file: item.file, emptyIcon: item.icon.isEmpty() }; };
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
  assert.equal(await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].isAlwaysOnTop()), true);

  // Resize to the minimum PC window and check for horizontal overflow.
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(720, 520));
  assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), true);
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(1120, 760));
  await page.screenshot({ path: path.join(__dirname, '../dist/desktop-preview.png') });
  await app.close(); app = null;

  // Reopen with the same data; source folder is removed to prove private copies are used.
  await fs.rm(folder, { recursive: true });
  app = await electron.launch({ args: [path.join(__dirname, '..')], env: { ...process.env, CONPOCKET_TEST_DATA: profile } });
  page = await app.firstWindow();
  page.on('pageerror', error => errors.push(error.message));
  await page.waitForSelector('.sticker-card');
  const restored = await page.evaluate(() => window.pocket.list());
  assert.equal(restored.stickers.length, 4);
  assert.equal(restored.stickers.find(item => item.id === png.id).favorite, true);
  assert.equal(restored.stickers.find(item => item.id === png.id).name, '반가워요');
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
  assert.deepEqual(errors, []);
});
