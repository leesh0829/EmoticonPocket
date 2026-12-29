const fs = require('node:fs/promises');
const path = require('node:path');
const { randomUUID } = require('node:crypto');

const MAX_BYTES = 12 * 1024 * 1024;
const MAX_COUNT = 400;
const EXTENSIONS = new Set(['.png', '.gif', '.webp', '.jpg', '.jpeg']);
const MIME = { '.png': 'image/png', '.gif': 'image/gif', '.webp': 'image/webp', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg' };

function title(value) {
  if (typeof value !== 'string' || !value.trim() || value.trim().length > 120) {
    throw new Error('이름은 1~120자로 입력해 주세요.');
  }
  return value.trim();
}

function mimeOf(bytes) {
  if (bytes.subarray(0, 8).equals(Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]))) return 'image/png';
  if (/^GIF8[79]a$/.test(bytes.toString('ascii', 0, 6))) return 'image/gif';
  if (bytes[0] === 255 && bytes[1] === 216 && bytes[2] === 255) return 'image/jpeg';
  if (bytes.toString('ascii', 0, 4) === 'RIFF' && bytes.toString('ascii', 8, 12) === 'WEBP') return 'image/webp';
  throw new Error('PNG, GIF, WebP, JPG 이미지 파일을 선택해 주세요.');
}

class Library {
  constructor(directory, inspectImage) {
    this.directory = directory;
    this.inspectImage = inspectImage;
    this.state = { version: 1, packs: [{ id: 'default', name: '내 이모티콘' }], stickers: [] };
    this.queue = Promise.resolve();
  }

  async init() {
    await fs.mkdir(path.join(this.directory, 'images'), { recursive: true });
    try {
      const saved = JSON.parse(await fs.readFile(path.join(this.directory, 'library.json'), 'utf8'));
      if (saved.version !== 1 || !Array.isArray(saved.packs) || !Array.isArray(saved.stickers)
        || !saved.packs.some(pack => pack.id === 'default')) throw new Error('Invalid library');
      const packIds = new Set(saved.packs.map(pack => pack.id));
      for (const item of saved.stickers) {
        if (!/^[a-f0-9-]{36}$/.test(item.id) || typeof item.sourceName !== 'string'
          || /[\\/]/.test(item.sourceName) || item.sourceName === '.' || item.sourceName === '..'
          || !packIds.has(item.packId) || !MIME[path.extname(item.sourceName).toLowerCase()]) {
          throw new Error('Invalid image record');
        }
      }
      this.state = saved;
    } catch (error) {
      if (error.code !== 'ENOENT') throw new Error('보관함 정보를 읽지 못했어요. library.json을 백업한 뒤 확인해 주세요.', { cause: error });
    }
    return this.snapshot();
  }

  snapshot() {
    const packs = this.state.packs.map(pack => {
      const cover = this.state.stickers.find(item => item.packId === pack.id && item.id === pack.coverStickerId)
        || this.state.stickers.find(item => item.packId === pack.id);
      return { ...pack, coverStickerId: cover?.id || null, coverUrl: cover ? `pocket-image://library/${cover.id}` : null };
    });
    return structuredClone({ ...this.state, packs, stickers: this.state.stickers.map(item => ({
      ...item, url: `pocket-image://library/${item.id}`,
    })) });
  }

  async save() {
    const temporary = path.join(this.directory, 'library.json.tmp');
    await fs.writeFile(temporary, JSON.stringify(this.state, null, 2), { mode: 0o600 });
    await fs.rename(temporary, path.join(this.directory, 'library.json'));
  }

  mutate(operation) {
    const work = this.queue.then(async () => {
      const previous = structuredClone(this.state);
      try { return await operation(); }
      catch (error) { this.state = previous; throw error; }
    });
    this.queue = work.catch(() => {});
    return work;
  }

  pack(id) {
    const pack = this.state.packs.find(item => item.id === id);
    if (!pack) throw new Error('묶음을 찾을 수 없어요.');
    return pack;
  }

  sticker(id) {
    const sticker = this.state.stickers.find(item => item.id === id);
    if (!sticker) throw new Error('이모티콘을 찾을 수 없어요.');
    return sticker;
  }

  file(id) {
    const item = this.sticker(id);
    return path.join(this.directory, 'images', item.id, item.sourceName);
  }

  createPack(name) {
    return this.mutate(async () => {
      const pack = { id: randomUUID(), name: title(name) };
      this.state.packs.push(pack);
      await this.save();
      return pack.id;
    });
  }

  renamePack(id, name) {
    return this.mutate(async () => { this.pack(id).name = title(name); await this.save(); });
  }

  setPackCover(packId, stickerId) {
    return this.mutate(async () => {
      const pack = this.pack(packId);
      const item = this.sticker(stickerId);
      if (item.packId !== pack.id) throw new Error('이 묶음에 등록된 이미지를 선택해 주세요.');
      pack.coverStickerId = item.id;
      await this.save();
    });
  }

  renameSticker(id, name) {
    return this.mutate(async () => { this.sticker(id).name = title(name); await this.save(); });
  }

  toggleFavorite(id) {
    return this.mutate(async () => {
      const item = this.sticker(id);
      item.favorite = !item.favorite;
      await this.save();
    });
  }

  deleteSticker(id) {
    return this.mutate(async () => {
      const item = this.sticker(id);
      const pack = this.pack(item.packId);
      if (pack.coverStickerId === id) delete pack.coverStickerId;
      this.state.stickers = this.state.stickers.filter(item => item.id !== id);
      await this.save();
      // A failed cleanup leaves an orphan, never a broken metadata reference.
      await fs.rm(path.join(this.directory, 'images', id), { recursive: true, force: true }).catch(() => {});
    });
  }

  async importFolder(directory) {
    const info = await fs.lstat(directory);
    if (!info.isDirectory()) throw new Error('폴더를 선택해 주세요.');
    const entries = await fs.readdir(directory, { withFileTypes: true });
    const files = entries.filter(entry => entry.isFile() && EXTENSIONS.has(path.extname(entry.name).toLowerCase()))
      .sort((a, b) => a.name.localeCompare(b.name, 'ko')).map(entry => path.join(directory, entry.name));
    return this.importFiles(files, null, path.basename(directory));
  }

  importFiles(files, packId = 'default', folderName = null) {
    return this.mutate(async () => {
      if (!Array.isArray(files) || files.some(file => typeof file !== 'string' || !path.isAbsolute(file))) {
        throw new Error('올바른 파일을 선택해 주세요.');
      }
      let pack = folderName === null ? this.pack(packId) : this.state.packs.find(item => item.name === folderName);
      const newPack = !pack;
      if (newPack) pack = { id: randomUUID(), name: title(folderName) };
      const members = this.state.stickers.filter(item => item.packId === pack.id);
      const names = new Set(members.map(item => item.sourceName));
      const result = { added: 0, skipped: 0, failed: [], packId: pack.id };
      const created = [];
      try {
        for (const file of files) {
          const sourceName = path.basename(file);
          if (names.has(sourceName)) { result.skipped++; continue; }
          let destination;
          try {
            if (members.length + result.added >= MAX_COUNT) throw new Error('묶음당 최대 400개까지 등록할 수 있어요.');
            const info = await fs.lstat(file);
            if (!info.isFile()) throw new Error('일반 이미지 파일을 선택해 주세요.');
            if (!info.size || info.size > MAX_BYTES) throw new Error('파일당 12MB 이하의 이미지를 선택해 주세요.');
            const bytes = await fs.readFile(file);
            if (bytes.length > MAX_BYTES) throw new Error('파일당 12MB까지 등록할 수 있어요.');
            const mime = mimeOf(bytes);
            if (MIME[path.extname(sourceName).toLowerCase()] !== mime) throw new Error('이미지 형식과 파일 확장자가 일치하지 않아요.');
            const size = await this.inspectImage(bytes);
            if (!size || size.width <= 0 || size.height <= 0) throw new Error('이미지를 읽을 수 없어요.');
            if (size.width > 4096 || size.height > 4096) throw new Error('가로·세로 4096px 이하의 이미지를 선택해 주세요.');
            const id = randomUUID();
            destination = path.join(this.directory, 'images', id);
            await fs.mkdir(destination);
            await fs.writeFile(path.join(destination, sourceName), bytes, { mode: 0o600 });
            created.push(destination);
            this.state.stickers.push({ id, packId: pack.id, sourceName, name: path.parse(sourceName).name,
              mime, bytes: bytes.length, width: size.width, height: size.height, favorite: false, createdAt: Date.now() });
            names.add(sourceName);
            result.added++;
          } catch (error) {
            if (destination) await fs.rm(destination, { recursive: true, force: true }).catch(() => {});
            result.failed.push({ name: sourceName, reason: error.message });
          }
        }
        if (result.added) {
          if (newPack) this.state.packs.push(pack);
          await this.save();
        } else if (newPack) result.packId = null;
        return result;
      } catch (error) {
        await Promise.all(created.map(directory => fs.rm(directory, { recursive: true, force: true }).catch(() => {})));
        throw error;
      }
    });
  }
}

module.exports = { Library, MAX_BYTES, MAX_COUNT, mimeOf };
