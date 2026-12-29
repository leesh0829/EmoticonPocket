'use strict';
const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const crypto = require('node:crypto');
const { EventEmitter } = require('node:events');
const { newer, manifest, discover, verify, transfer, installUpdates, MAX_JSON } = require('./client.cjs');
const cfg = { applicationId: 'test.app', repository: 'approved/app', tagPrefix: 'desktop-v' };
const body = Buffer.from('verified installer');
const info = { applicationId: cfg.applicationId, version: '1.2.0', assetUrl: 'https://github.com/approved/app/releases/download/desktop-v1.2.0/app-setup.exe', sha256: crypto.createHash('sha256').update(body).digest('hex'), size: body.length, releaseUrl: 'https://github.com/approved/app/releases/tag/desktop-v1.2.0', format: 'nsis' };
test('numeric stable versions reject prerelease, downgrade, malformed and overflow', () => {
  assert(newer('1.10.0', '1.2.0')); assert(!newer('1.2.0', '1.2.0')); assert(!newer('1.1.9', '1.2.0'));
  for (const v of ['1.2.3-beta', 'v1.2.3', '01.2.3', '1.2', '9999999999999999999.0.0']) assert.throws(() => newer(v, '1.0.0'));
});
test('manifest rejects foreign repositories, paths, mismatched app/version/size/hash/format', () => {
  assert.equal(manifest(info, cfg, '1.1.0', 'nsis', 'desktop-v1.2.0'), info);
  for (const delta of [{ applicationId: 'wrong' }, { version: '1.0.0' }, { size: 0 }, { size: 536870913 }, { sha256: 'bad' }, { format: 'zip' }, { assetUrl: info.assetUrl.replace('approved/app', 'foreign/app') }, { assetUrl: info.assetUrl.replace('https:', 'http:') }, { assetUrl: info.assetUrl + '?token=bad' }, { releaseUrl: info.releaseUrl + '/extra' }, { assetUrl: info.assetUrl.replace('app-setup.exe', '%2e%2e%2fattack.exe') }]) assert.throws(() => manifest({ ...info, ...delta }, cfg, '1.1.0', 'nsis', 'desktop-v1.2.0'));
});
test('desktop discovery ignores Android latest, drafts and prereleases and caps JSON', async () => {
  const requests = [];
  const fetcher = async (url, cap) => { requests.push(url); assert.equal(cap, MAX_JSON); return Buffer.from(JSON.stringify(url.includes('api.github.com') ? [{ tag_name: 'v99.0.0' }, { tag_name: 'desktop-v2.0.0', prerelease: true }, { tag_name: 'desktop-v3.0.0', draft: true }, { tag_name: 'desktop-v1.2.0' }] : info)); };
  assert.equal((await discover(cfg, '1.1.0', 'nsis', null, fetcher)).version, '1.2.0');
  assert.match(requests[1], /desktop-v1.2.0\/update-windows.json$/);
  assert.equal(await discover({ ...cfg, repository: null }, '1.0.0', 'nsis'), null);
  await assert.rejects(discover(cfg, '1.0.0', 'nsis', null, async () => { throw Error('offline'); }), /offline/);
});
test('download verifier rejects corruption and truncated payload; transport refuses foreign CDN', async () => {
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'update-test-')); const file = path.join(dir, 'payload.exe');
  try { await fs.writeFile(file, body); await verify(file, info); await fs.writeFile(file, Buffer.alloc(body.length)); await assert.rejects(verify(file, info), /digest/); await fs.writeFile(file, 'short'); await assert.rejects(verify(file, info), /size/); } finally { await fs.rm(dir, { recursive: true, force: true }); }
  await assert.rejects(transfer('https://evil.example/file', 100), /Untrusted/);
});
test('framework lifecycle is manual, validates payload, flushes state, then requests NSIS restart; cancel leaves app running', async () => {
  const original = process.platform; Object.defineProperty(process, 'platform', { value: 'win32', configurable: true });
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'update-framework-'));
  const resources = process.resourcesPath; process.resourcesPath = dir;
  const portable = process.env.PORTABLE_EXECUTABLE_FILE; delete process.env.PORTABLE_EXECUTABLE_FILE;
  try {
    await fs.writeFile(path.join(dir, 'app-update.yml'), 'provider: generic');
    const installer = path.join(dir, 'payload.exe'); await fs.writeFile(installer, body);
    let installed = 0, flushed = 0, downloads = 0, instance;
    class Updater extends EventEmitter {
      constructor() { super(); this.httpExecutor = {}; instance = this; }
      async checkForUpdates() { return { updateInfo: { version: info.version, files: [{ url: 'app-setup.exe', size: info.size, sha512: crypto.createHash('sha512').update(body).digest('base64') }] } }; }
      async downloadUpdate() { downloads++; assert.equal(this.autoDownload, false); assert.equal(this.autoInstallOnAppQuit, false); return [installer]; }
      quitAndInstall(silent, restart) { assert.equal(flushed, 1); assert.equal(silent, false); assert.equal(restart, true); installed++; }
    }
    class CancellationToken { cancel() { this.cancelled = true; } }
    const app = Object.assign(new EventEmitter(), { isPackaged: true, getVersion: () => '1.1.0', getPath: () => dir, quit: () => assert.fail('unexpected quit') });
    const Menu = { getApplicationMenu: () => null, buildFromTemplate: template => ({ items: template }), setApplicationMenu() {} };
    let decisions = [0, 0]; const dialog = { showMessageBox: async () => ({ response: decisions.shift() ?? 1 }) };
    const fetcher = async url => Buffer.from(JSON.stringify(url.includes('api.github.com') ? [{ tag_name: 'desktop-v1.2.0' }] : info));
    const updates = installUpdates({ app, Menu, dialog }, { ...cfg, beforeInstall: async () => { flushed++; } }, { transfer: fetcher, updater: { NsisUpdater: Updater }, builderRuntime: { CancellationToken } });
    await updates.check(); assert.equal(installed, 1); assert.equal(downloads, 1);
    decisions = [1]; await updates.check(); assert.equal(installed, 1); assert.equal(downloads, 1);
    decisions = [0, 1]; await updates.check(); assert.equal(installed, 1); assert.equal(downloads, 2);
    decisions = [0]; await fs.writeFile(installer, Buffer.alloc(body.length)); await updates.check(); assert.equal(installed, 1);
    assert.equal(typeof instance.httpExecutor.download, 'function');
  } finally {
    Object.defineProperty(process, 'platform', { value: original, configurable: true }); process.resourcesPath = resources;
    if (portable !== undefined) process.env.PORTABLE_EXECUTABLE_FILE = portable;
    await fs.rm(dir, { recursive: true, force: true });
  }
});

test('bounded HTTPS transport rejects oversized streams, rate limits and cancellation', async () => {
  const https = require('node:https');
  const { Readable } = require('node:stream');
  const original = https.get;
  let mode = 'oversize';
  https.get = (_url, options, callback) => {
    const request = new EventEmitter();
    request.destroy = error => request.emit('error', error);
    if (options.signal) options.signal.addEventListener('abort', () => request.destroy(Error('cancelled')), { once: true });
    process.nextTick(() => {
      if (mode === 'cancel') return;
      const response = Readable.from([Buffer.from('12345')]);
      response.statusCode = mode === 'rate' ? 429 : 200;
      response.headers = {};
      callback(response);
    });
    return request;
  };
  try {
    await assert.rejects(transfer('https://github.com/approved/app', 2), /exceeds/);
    mode = 'rate'; await assert.rejects(transfer('https://github.com/approved/app', 20), /429/);
    mode = 'cancel'; const controller = new AbortController();
    const pending = transfer('https://github.com/approved/app', 20, controller.signal);
    controller.abort(); await assert.rejects(pending, /cancelled/);
  } finally { https.get = original; }
});
test('publisher uses real package version and artifact bytes and rejects a foreign tag', async () => {
  const { spawnSync } = require('node:child_process');
  const configuration = require('./config.json');
  const current = require('../package.json').version;
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'update-publish-'));
  try {
    await fs.writeFile(path.join(directory, 'App-setup.exe'), body);
    if (!configuration.installerOnly) {
      await fs.writeFile(path.join(directory, 'App-portable.exe'), body);
      await fs.writeFile(path.join(directory, 'App.zip'), body);
    }
    const result = spawnSync(process.execPath, [path.join(__dirname, 'publish.cjs'), directory], { encoding: 'utf8' });
    if (!configuration.repository) { assert.notEqual(result.status, 0); return; }
    assert.equal(result.status, 0, result.stderr);
    const emitted = JSON.parse(await fs.readFile(path.join(directory, configuration.installerOnly ? 'update-windows.json' : 'update-windows-portable.json'), 'utf8'));
    assert.equal(emitted.version, current); assert.equal(emitted.applicationId, configuration.applicationId);
    assert.equal(emitted.sha256, info.sha256); assert.equal(emitted.size, body.length);
    assert.equal(emitted.format, configuration.installerOnly ? 'nsis' : configuration.zipOnly ? 'zip' : 'exe');
    if (configuration.installerOnly) {
      assert.equal((await fs.readdir(directory)).some(name => name.endsWith('.zip') || name === 'update-windows-portable.json'), false);
      assert.match(await fs.readFile(path.join(directory, 'latest.yml'), 'utf8'), /sha512:/);
    }
    assert.match(emitted.assetUrl, new RegExp(configuration.tagPrefix + current));
    const invalid = spawnSync(process.execPath, [path.join(__dirname, 'publish.cjs'), directory, 'v999.0.0']);
    assert.notEqual(invalid.status, 0);
  } finally { await fs.rm(directory, { recursive: true, force: true }); }
});

test('pinned real electron-updater parses generated-style metadata and uses bounded adapter through downloadUpdate', async () => {
  const { NsisUpdater } = require('electron-updater');
  const builderRuntime = require('builder-util-runtime');
  assert.equal(require('electron-updater/package.json').version, '6.8.11');
  const original = process.platform; Object.defineProperty(process, 'platform', { value: 'win32', configurable: true });
  const resources = process.resourcesPath;
  const portable = process.env.PORTABLE_EXECUTABLE_FILE; delete process.env.PORTABLE_EXECUTABLE_FILE;
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'real-updater-')); process.resourcesPath = directory;
  try {
    const configFile = path.join(directory, 'app-update.yml');
    await fs.writeFile(configFile, 'provider: generic\nurl: https://github.com/approved/app/releases/latest/download/\n');
    const adapter = { version: '1.1.0', name: 'UpdaterTest', isPackaged: true, userDataPath: directory, baseCachePath: directory, appUpdateConfigPath: configFile, whenReady: async () => {} };
    let installed = 0, downloaded = 0, flushed = 0;
    class RealUpdater extends NsisUpdater {
      constructor(options) { super(null, adapter); this.httpExecutor = {}; this.setFeedURL(options); this.logger = null; }
      quitAndInstall(silent, restart) { assert.equal(flushed, 1); assert.equal(silent, false); assert.equal(restart, true); assert(this.installerPath); installed++; }
    }
    const app = Object.assign(new EventEmitter(), { isPackaged: true, getVersion: () => '1.1.0', getPath: () => directory });
    const Menu = { getApplicationMenu: () => null, buildFromTemplate: template => ({ items: template }), setApplicationMenu() {} };
    const dialog = { showMessageBox: async () => ({ response: 0 }) };
    const fetcher = async (url, cap, signal, destination) => {
      if (destination) { assert.equal(cap, info.size); await fs.writeFile(destination, body, { flag: 'wx' }); downloaded++; return body.length; }
      assert.equal(cap, MAX_JSON);
      if (url.includes('latest.yml')) return Buffer.from(`version: 1.2.0\nfiles:\n  - url: app-setup.exe\n    sha512: ${crypto.createHash('sha512').update(body).digest('base64')}\n    size: ${body.length}\n`);
      return Buffer.from(JSON.stringify(url.includes('api.github.com') ? [{ tag_name: 'desktop-v1.2.0' }] : info));
    };
    await installUpdates({ app, Menu, dialog }, { ...cfg, beforeInstall: async () => { flushed++; } }, { transfer: fetcher, updater: { NsisUpdater: RealUpdater }, builderRuntime }).check();
    assert.equal(downloaded, 1); assert.equal(installed, 1);
  } finally {
    Object.defineProperty(process, 'platform', { value: original, configurable: true }); process.resourcesPath = resources;
    if (portable !== undefined) process.env.PORTABLE_EXECUTABLE_FILE = portable;
    await fs.rm(directory, { recursive: true, force: true });
  }
});

test('portable preflight waits for flush; rejected/timeout flush aborts before authorization even on later quit', async () => {
  const original = process.platform; Object.defineProperty(process, 'platform', { value: 'win32', configurable: true });
  const resources = process.resourcesPath;
  const directory = await fs.mkdtemp(path.join(os.tmpdir(), 'transaction-test-')); process.resourcesPath = directory;
  try {
    const fixture = { ...info, format: 'zip', assetUrl: info.assetUrl.replace('app-setup.exe', 'app.zip') };
    let orders = [], release, prepared;
    const reached = new Promise(resolve => { prepared = resolve; });
    const flush = new Promise(resolve => { release = resolve; });
    const app = Object.assign(new EventEmitter(), { isPackaged:true, getVersion:()=> '1.1.0', getPath:()=>directory, quit:()=>{ orders.push('quit'); app.emit('before-quit'); } });
    const Menu={getApplicationMenu:()=>null, buildFromTemplate:items=>({items}),setApplicationMenu(){}};
    const dialog={showMessageBox:async()=>({response:0})};
    const deps={transfer:async(url,cap,signal,dest)=> {if(dest){await fs.writeFile(dest,body); return body.length;} return Buffer.from(JSON.stringify(url.includes('api.github.com')?[{tag_name:'desktop-v1.2.0'}]:fixture));}, preparePortable:async()=> { orders.push('ready');prepared();return {authorize(){orders.push('authorize');},async abort(){orders.push('abort');}}; }};
    const config={...cfg,zipOnly:true,beforeInstall:async()=>{orders.push('flush');await flush;orders.push('flushed');}};
    const updates=installUpdates({app,Menu,dialog},config,deps); const pending=updates.check(); await reached;
    await new Promise(resolve=>setImmediate(resolve)); assert.deepEqual(orders,['ready','flush']); release(); await pending;
    assert.deepEqual(orders,['ready','flush','flushed','authorize','quit']);
    orders=[];config.beforeInstall=async()=>{throw Error('disk write failed');}; await updates.check();
    app.emit('before-quit'); assert.deepEqual(orders,['ready','abort']);
    orders=[];config.beforeInstall=async()=>new Promise(()=>{});config.flushTimeoutMs=10; await updates.check();app.emit('before-quit'); assert.deepEqual(orders,['ready','abort']);
    assert.equal((await fs.readdir(directory)).filter(name=>name.startsWith('desktop-update-')).length,0); // Mock committed transaction has no active helper/recovery record and is reaped.
  } finally {Object.defineProperty(process,'platform',{value:original,configurable:true});process.resourcesPath=resources;await fs.rm(directory,{recursive:true,force:true});}
});
test('staging retention preserves active work and at most one bounded-age recovery', async()=>{
  const {cleanupStages}=require('./client.cjs');const dir=await fs.mkdtemp(path.join(os.tmpdir(),'stage-policy-'));
  try {
    for(const name of ['desktop-update-old','desktop-update-new','desktop-update-active','desktop-update-abandoned']){await fs.mkdir(path.join(dir,name));}
    for(const name of ['old','new'])await fs.writeFile(path.join(dir,'desktop-update-'+name,'result.txt'),'recovery');
    await fs.writeFile(path.join(dir,'desktop-update-active','active'),'active');
    const earlier=new Date(Date.now()-10000);await fs.utimes(path.join(dir,'desktop-update-old'),earlier,earlier);
    await cleanupStages(dir);assert.deepEqual((await fs.readdir(dir)).sort(),['desktop-update-active','desktop-update-new']);
    await cleanupStages(dir,Date.now()+8*86400000);assert.equal((await fs.readdir(dir)).length,0);
  }finally{await fs.rm(dir,{recursive:true,force:true});}
});

test('ConPocket admission barrier waits for delayed library/shortcut persistence and reopens after rejected flush',async()=>{
  const {persistenceBarrier}=require('./persistence.cjs');let release;let saved=false;const barrier=persistenceBarrier(async()=>{assert(saved);});
  const pending=barrier.run(async()=>{await new Promise(resolve=>release=resolve);saved=true;});await new Promise(resolve=>setImmediate(resolve));
  const drain=barrier.prepare(new AbortController().signal);await assert.rejects(barrier.run(()=>{}),/preparation/);assert.equal(saved,false);release();await pending;await drain;
  barrier.reopen();assert.equal(await barrier.run(()=>42),42);
  let reject;const failing=barrier.run(()=>new Promise((_,failure)=>reject=failure));await new Promise(resolve=>setImmediate(resolve));const failure=barrier.prepare();reject(Error('settings write failed'));await assert.rejects(failing);await assert.rejects(failure);assert.equal(await barrier.run(()=>43),43);
});

test('actual existing ConPocket packaged ZIP root inventory is exactly accepted and retains Electron license',()=>{
 const inventory=require('./packaged-inventory.json');const allowed=require('./runtime-root-files.json');
 assert(inventory.entries.length>500);assert(inventory.entries.includes('LICENSE.electron.txt'));
 const root=inventory.entries.filter(n=>!n.includes('/')&&n!=='EmoticonPocket.exe');assert.deepEqual(root,allowed);
 assert(!allowed.includes('settings.json'));assert(!allowed.includes('library.json'));
});
