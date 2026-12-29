const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { Library, MAX_BYTES, MAX_COUNT } = require('../src/library.cjs');

const png = path.join(__dirname, '../src/icon.png');
async function fixture(t, inspect = () => ({ width: 128, height: 128 })) {
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'pocket-library-'));
  t.after(() => fs.rm(directory, { recursive: true, force: true }));
  const source = path.join(directory, '인사');
  await fs.mkdir(source);
  const library = new Library(path.join(directory, 'data'), inspect);
  await library.init();
  await fs.copyFile(png, path.join(source, '안녕.png'));
  return { library, source, directory };
}

test('folder import keeps bytes, names, duplicates, and a single pack across restarts', async t => {
  const { library, source } = await fixture(t);
  await fs.writeFile(path.join(source, '설명.txt'), 'not an image');
  await fs.mkdir(path.join(source, '하위폴더'));
  await fs.copyFile(png, path.join(source, '하위폴더', '제외.png'));
  const first = await library.importFolder(source);
  assert.equal(first.added, 1);
  let [item] = library.snapshot().stickers;
  assert.equal(item.sourceName, '안녕.png');
  assert.deepEqual(await fs.readFile(library.file(item.id)), await fs.readFile(png));
  await library.renameSticker(item.id, '반가워요');
  await library.toggleFavorite(item.id);
  const again = await library.importFolder(source);
  assert.equal(again.skipped, 1);
  assert.equal(again.packId, first.packId);
  await fs.copyFile(png, path.join(source, '감사.png'));
  assert.equal((await library.importFolder(source)).added, 1);
  const reopened = new Library(library.directory, library.inspectImage);
  await reopened.init();
  item = reopened.sticker(item.id);
  assert.equal(item.name, '반가워요');
  assert.equal(item.favorite, true);
  assert.equal(reopened.snapshot().packs.length, 2);
  await fs.rm(source, { recursive: true });
  assert.deepEqual(await fs.readFile(reopened.file(item.id)), await fs.readFile(png));
});

test('invalid files, symlinks, size and dimensions fail independently without empty packs', async t => {
  const { library, source } = await fixture(t);
  await fs.writeFile(path.join(source, '손상.png'), 'bad data');
  const huge = path.join(source, '큼.png');
  const handle = await fs.open(huge, 'w');
  await handle.truncate(MAX_BYTES + 1);
  await handle.close();
  const link = path.join(source, '링크.png');
  await fs.symlink(png, link);
  const result = await library.importFiles([path.join(source, '안녕.png'), path.join(source, '손상.png'), huge, link]);
  assert.equal(result.added, 1);
  assert.equal(result.failed.length, 3);
  library.inspectImage = () => ({ width: 4097, height: 10 });
  const before = library.snapshot();
  const rejected = await library.importFolder(source);
  assert.equal(rejected.added, 0);
  assert.equal(rejected.packId, null);
  assert.deepEqual(library.snapshot(), before);
  await assert.rejects(library.importFiles(['../escape.png']), /올바른/);
});

test('per-pack capacity and concurrent imports cannot lose updates or bypass limits', async t => {
  const { library, source } = await fixture(t);
  const pack = await library.createPack('두 번째');
  const file = path.join(source, '안녕.png');
  await Promise.all([library.importFiles([file], 'default'), library.importFiles([file], pack)]);
  assert.equal(library.snapshot().stickers.length, 2);
  const item = library.snapshot().stickers[0];
  library.state.stickers = Array.from({ length: MAX_COUNT }, (_, i) => ({ ...item, id: `test-${i}`, sourceName: `기존-${i}.png` }));
  const results = await Promise.all([library.importFiles([file]), library.importFiles([file])]);
  assert.ok(results.every(result => result.added === 0 && result.failed.length === 1));
  assert.equal(library.snapshot().stickers.length, MAX_COUNT);
});

test('failed metadata writes roll back additions and preserve existing images', async t => {
  const { library, source } = await fixture(t);
  await library.importFiles([path.join(source, '안녕.png')]);
  const before = library.snapshot();
  const item = before.stickers[0];
  const originalSave = library.save.bind(library);
  library.save = async () => { throw new Error('disk full'); };
  await assert.rejects(library.renameSticker(item.id, '바뀐 이름'), /disk full/);
  await assert.rejects(library.deleteSticker(item.id), /disk full/);
  await fs.copyFile(png, path.join(source, '새파일.png'));
  await assert.rejects(library.importFiles([path.join(source, '새파일.png')]), /disk full/);
  assert.deepEqual(library.snapshot(), before);
  assert.deepEqual(await fs.readFile(library.file(item.id)), await fs.readFile(png));
  assert.equal((await fs.readdir(path.join(library.directory, 'images'))).length, 1);
  library.save = originalSave;
  await library.renameSticker(item.id, '정상 저장');
  await library.deleteSticker(item.id);
  assert.equal(library.snapshot().stickers.length, 0);
  await assert.rejects(fs.stat(path.join(library.directory, 'images', item.id)), { code: 'ENOENT' });
});

test('corrupt metadata is reported without overwriting it', async t => {
  const { library } = await fixture(t);
  const invalid = JSON.stringify({ version: 1, packs: [{ id: 'default' }], stickers: [{ id: '../../outside', sourceName: 'x.png', packId: 'default' }] });
  await fs.writeFile(path.join(library.directory, 'library.json'), invalid);
  await assert.rejects(new Library(library.directory, library.inspectImage).init(), /보관함 정보/);
  assert.equal(await fs.readFile(path.join(library.directory, 'library.json'), 'utf8'), invalid);
});

test('pack covers load legacy libraries, persist selections, and fall back after deleting the cover', async t => {
  const { library, source } = await fixture(t);
  await library.importFiles([path.join(source, '안녕.png')]);
  const first = library.snapshot().stickers[0];
  const savedBefore = await fs.readFile(path.join(library.directory, 'library.json'), 'utf8');
  assert.equal(JSON.parse(savedBefore).packs[0].coverStickerId, undefined);
  const legacy = new Library(library.directory, library.inspectImage);
  await legacy.init();
  assert.equal(legacy.snapshot().packs[0].coverStickerId, first.id);
  assert.equal(await fs.readFile(path.join(library.directory, 'library.json'), 'utf8'), savedBefore);
  await fs.copyFile(png, path.join(source, '감사.png'));
  await library.importFiles([path.join(source, '감사.png')]);
  const second = library.snapshot().stickers[1];
  const otherPack = await library.createPack('다른 묶음');
  await library.importFiles([path.join(source, '안녕.png')], otherPack);
  const foreign = library.snapshot().stickers.find(item => item.packId === otherPack);
  const before = library.snapshot();
  await assert.rejects(library.setPackCover('default', foreign.id), /이 묶음/);
  await assert.rejects(library.setPackCover('default', 'missing'), /이모티콘/);
  assert.deepEqual(library.snapshot(), before);
  await library.setPackCover('default', second.id);
  await library.renameSticker(second.id, '이름이 바뀌어도 대표 이미지');
  const reopened = new Library(library.directory, library.inspectImage);
  await reopened.init();
  assert.equal(reopened.snapshot().packs[0].coverStickerId, second.id);
  assert.equal(reopened.snapshot().packs[0].coverUrl, `pocket-image://library/${second.id}`);
  await reopened.deleteSticker(second.id);
  assert.equal(reopened.snapshot().packs[0].coverStickerId, first.id);
  await reopened.deleteSticker(first.id);
  assert.equal(reopened.snapshot().packs[0].coverStickerId, null);
  assert.equal(reopened.snapshot().packs[0].coverUrl, null);
  assert.equal(reopened.snapshot().packs.find(pack => pack.id === otherPack).coverStickerId, foreign.id);
});

test('failed cover writes preserve the previous cover and the mutation queue stays usable', async t => {
  const { library, source } = await fixture(t);
  await fs.copyFile(png, path.join(source, '감사.png'));
  await library.importFolder(source);
  const [first, second] = library.snapshot().stickers;
  const packId = first.packId;
  await library.setPackCover(packId, first.id);
  const before = library.snapshot();
  const saved = await fs.readFile(path.join(library.directory, 'library.json'), 'utf8');
  const save = library.save.bind(library);
  library.save = async () => { throw new Error('disk full'); };
  await assert.rejects(library.setPackCover(packId, second.id), /disk full/);
  assert.deepEqual(library.snapshot(), before);
  assert.equal(await fs.readFile(path.join(library.directory, 'library.json'), 'utf8'), saved);
  library.save = save;
  await library.setPackCover(packId, second.id);
  assert.equal(library.snapshot().packs.find(pack => pack.id === packId).coverStickerId, second.id);
});

test('missing or foreign stored cover references display a cover from the correct pack', async t => {
  const { library, source } = await fixture(t);
  await library.importFiles([path.join(source, '안녕.png')]);
  const own = library.snapshot().stickers[0];
  const otherPack = await library.createPack('다른 묶음');
  await library.importFiles([path.join(source, '안녕.png')], otherPack);
  const foreign = library.snapshot().stickers.find(item => item.packId === otherPack);
  for (const invalid of ['missing', foreign.id]) {
    library.state.packs[0].coverStickerId = invalid;
    await library.save();
    const reopened = new Library(library.directory, library.inspectImage);
    await reopened.init();
    assert.equal(reopened.snapshot().packs[0].coverStickerId, own.id);
  }
});
