const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { inventory, render } = require('./owned-files.cjs');
test('owned inventory covers real nested package files with safe NSIS escaping and deterministic empty-directory cleanup', async t => {
  const root = await fs.mkdtemp(path.join(os.tmpdir(), 'pocket-owned-'));
  t.after(() => fs.rm(root, { recursive: true, force: true }));
  await fs.mkdir(path.join(root, 'resources/native'), { recursive: true });
  await fs.writeFile(path.join(root, 'EmoticonPocket.exe'), 'runtime');
  await fs.writeFile(path.join(root, 'resources/native/price$.node'), 'binding');
  const owned = await inventory(root);
  assert.deepEqual(owned.files, ['EmoticonPocket.exe', 'resources/native/price$.node']);
  assert.deepEqual(owned.directories, ['resources/native', 'resources']);
  const script = render(owned);
  assert(script.includes('price$$.node'));
  assert(script.includes('Rename "$INSTDIR\\EmoticonPocket.exe"'));
  assert(script.includes('toy_move_failed:'));
  assert(script.includes('!insertmacro ToyRestoreOwnedFiles'));
  assert.equal(/RMDir\s+\/r/i.test(script), false);
  assert.equal(script.includes('user-sentinel.txt'), false);
});
test('package inventory refuses links outside the staged application', async t => {
  const root = await fs.mkdtemp(path.join(os.tmpdir(), 'pocket-owned-link-'));
  t.after(() => fs.rm(root, { recursive: true, force: true }));
  await fs.symlink(os.tmpdir(), path.join(root, 'foreign'), process.platform === 'win32' ? 'junction' : 'dir');
  await assert.rejects(inventory(root), /link/i);
});
