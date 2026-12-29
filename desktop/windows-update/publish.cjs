'use strict';
// Run after native electron-builder packaging. No credentials or application sources are published.
const fs = require('node:fs');
const path = require('node:path');
const crypto = require('node:crypto');
const { version: current } = require('../package.json');
const cfg = require('./config.json');
const { newer, MAX_ASSET } = require('./client.cjs');
const [directory, inputTag] = process.argv.slice(2);
const tag = inputTag || `${cfg.tagPrefix}${current}`;
if (!directory || tag !== `${cfg.tagPrefix}${current}` || !cfg.repository) throw Error('Release tag must match the actual package version and configured feed');
newer(current, '0.0.0');
const names = fs.readdirSync(directory);
function emit(format, name, metadata) {
  const file = path.join(directory, name), content = fs.readFileSync(file);
  if (!content.length || content.length > MAX_ASSET) throw Error('Artifact exceeds update bounds');
  const info = { applicationId: cfg.applicationId, version: current, assetUrl: `https://github.com/${cfg.repository}/releases/download/${tag}/${encodeURIComponent(name)}`, sha256: crypto.createHash('sha256').update(content).digest('hex'), size: content.length, releaseUrl: `https://github.com/${cfg.repository}/releases/tag/${tag}`, format };
  fs.writeFileSync(path.join(directory, metadata), JSON.stringify(info, null, 2) + '\n');
}
function one(predicate) { const found = names.filter(predicate); if (found.length !== 1) throw Error('Expected exactly one matching Windows artifact'); return found[0]; }
if (!cfg.zipOnly) {
  const installer = one(n => n.endsWith('-setup.exe'));
  emit('nsis', installer, 'update-windows.json');
  const content = fs.readFileSync(path.join(directory, installer));
  const digest = crypto.createHash('sha512').update(content).digest('base64');
  fs.writeFileSync(path.join(directory, 'latest.yml'), `version: ${JSON.stringify(current)}\nfiles:\n  - url: ${JSON.stringify(installer)}\n    sha512: ${digest}\n    size: ${content.length}\npath: ${JSON.stringify(installer)}\nsha512: ${digest}\n`);
}
if (!cfg.installerOnly) emit(cfg.zipOnly ? 'zip' : 'exe', one(n => cfg.zipOnly ? n.endsWith('.zip') : n.endsWith('-portable.exe')), 'update-windows-portable.json');
