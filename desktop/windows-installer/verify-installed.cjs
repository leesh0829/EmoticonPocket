const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const asar = require('@electron/asar');
const root = path.resolve(__dirname, '..');
const installed = path.resolve(process.argv[2]);
const archive = path.join(installed, 'resources/app.asar');
const contents = asar.listPackage(archive).map(file => file.replaceAll('\\', '/'));
const packageInfo = JSON.parse(asar.extractFile(archive, 'package.json').toString());
assert.equal(packageInfo.version, require('../package.json').version);
const visit = directory => {
  for (const item of fs.readdirSync(directory, { withFileTypes: true })) {
    const file = path.join(directory, item.name);
    if (item.isDirectory()) visit(file);
    else if (item.isFile()) {
      const relative = path.relative(root, file).split(path.sep).join('/');
      assert.deepEqual(asar.extractFile(archive, relative), fs.readFileSync(file), `Installed source differs: ${relative}`);
    } else throw Error('Unexpected source link in installer fixture');
  }
};
visit(path.join(root, 'src'));
assert(contents.some(file => file.endsWith('/node_modules/koffi/index.js')) || contents.some(file => file.includes('/node_modules/koffi/')));
assert(fs.existsSync(path.join(installed, 'resources/app-update.yml')), 'NSIS updater configuration must be included');
const config = JSON.parse(asar.extractFile(archive, 'windows-update/config.json').toString());
assert.equal(config.zipOnly, false); assert.equal(config.installerOnly, true);
console.log('PASS: installed package includes all current popup/paste/group-tab source, native dependency and NSIS updater configuration.');

function digest(file) {
  const hash = crypto.createHash('sha256'), buffer = Buffer.alloc(65536);
  const fd = fs.openSync(file, 'r');
  try { let count; while ((count = fs.readSync(fd, buffer)) !== 0) hash.update(buffer.subarray(0, count)); }
  finally { fs.closeSync(fd); }
  return hash.digest('hex');
}
const staged = path.join(root, 'dist/win-unpacked');
function verifyPayload(directory) {
  for (const entry of fs.readdirSync(directory, { withFileTypes: true })) {
    const source = path.join(directory, entry.name);
    if (entry.isDirectory()) verifyPayload(source);
    else {
      const relative = path.relative(staged, source);
      assert.equal(digest(path.join(installed, relative)), digest(source), `Installed runtime differs: ${relative}`);
    }
  }
}
verifyPayload(staged);
console.log('PASS: every installed runtime file matches the real staged Windows package.');
