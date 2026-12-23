'use strict';
// Main-process only. No renderer supplied URLs, paths or commands.
const fs = require('node:fs');
const fsp = require('node:fs/promises');
const path = require('node:path');
const crypto = require('node:crypto');
const https = require('node:https');
const { spawn } = require('node:child_process');
const MAX_JSON = 1024 * 1024;
const MAX_ASSET = 512 * 1024 * 1024;
function version(v) {
  if (typeof v !== 'string' || !/^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/.test(v)) throw Error('Stable numeric version required');
  const parts = v.split('.').map(Number);
  if (parts.some(p => !Number.isSafeInteger(p))) throw Error('Invalid version');
  return parts;
}
function newer(next, current) {
  const a = version(next), b = version(current);
  for (let i = 0; i < 3; i++) { if (a[i] !== b[i]) return a[i] > b[i]; }
  return false;
}
function pinned(url, repo, type) {
  const u = new URL(url);
  const prefix = `/${repo}/releases/${type}/`;
  if (u.protocol !== 'https:' || u.hostname !== 'github.com' || u.port || u.username || u.password || u.search || u.hash || !u.pathname.startsWith(prefix)) throw Error('Foreign release URL');
  const tail = u.pathname.slice(prefix.length).split('/');
  if (tail.length !== (type === 'download' ? 2 : 1) || tail.some(x => !x || /[\\/\x00-\x1f]/.test(decodeURIComponent(x)) || ['.', '..'].includes(decodeURIComponent(x)))) throw Error('Invalid release path');
  return u;
}
function manifest(value, cfg, current, format, tag) {
  if (!value || value.applicationId !== cfg.applicationId || !newer(value.version, current) || value.format !== format || !Number.isSafeInteger(value.size) || value.size < 1 || value.size > MAX_ASSET || !/^[a-f0-9]{64}$/.test(value.sha256)) throw Error('Invalid update manifest');
  const asset = pinned(value.assetUrl, cfg.repository, 'download');
  const release = pinned(value.releaseUrl, cfg.repository, 'tag');
  if (asset.pathname.split('/').at(-2) !== tag || release.pathname.split('/').at(-1) !== tag) throw Error('Release mismatch');
  if (!decodeURIComponent(asset.pathname).endsWith(format === 'zip' ? '.zip' : '.exe')) throw Error('Wrong package format');
  return value;
}
// Redirects only go to GitHub's release CDN. Never forward credentials.
function transfer(url, cap, signal, output, redirects = 0) {
  return new Promise((resolve, reject) => {
    const u = new URL(url);
    if (u.protocol !== 'https:' || u.username || u.password || u.port || !['github.com', 'api.github.com', 'release-assets.githubusercontent.com', 'objects.githubusercontent.com'].includes(u.hostname) || redirects > 5) return reject(Error('Untrusted download location'));
    const chunks = []; let total = 0, writer, settled = false;
    const done = (error, value) => { if (settled) return; settled = true; clearTimeout(deadline); if (error) { writer?.destroy(); reject(error); } else resolve(value); };
    const request = https.get(u, { signal, headers: { 'User-Agent': 'WindowsDesktopUpdate/1', Accept: 'application/vnd.github+json' } }, response => {
      if ([301, 302, 303, 307, 308].includes(response.statusCode)) {
        response.resume(); clearTimeout(deadline);
        return transfer(new URL(response.headers.location, u).href, cap, signal, output, redirects + 1).then(x => done(null, x), done);
      }
      if (response.statusCode !== 200 || Number(response.headers['content-length'] || 0) > cap) { response.destroy(); return done(Error(`Download rejected (${response.statusCode})`)); }
      if (output) { writer = fs.createWriteStream(output, { flags: 'wx' }); writer.on('error', done); }
      response.on('data', chunk => {
        total += chunk.length;
        if (total > cap) { response.destroy(); return done(Error('Download exceeds limit')); }
        if (writer) { if (!writer.write(chunk)) { response.pause(); writer.once('drain', () => response.resume()); } }
        else chunks.push(chunk);
      });
      response.on('error', done);
      response.on('end', () => { if (writer) writer.end(() => done(null, total)); else done(null, Buffer.concat(chunks)); });
    });
    const deadline = setTimeout(() => request.destroy(Error('Update request timed out')), output ? 10 * 60_000 : 20_000);
    request.on('error', done);
  });
}
async function json(url, signal, fetcher = transfer) { return JSON.parse((await fetcher(url, MAX_JSON, signal)).toString('utf8')); }
async function verify(file, info) {
  const st = await fsp.stat(file);
  if (!st.isFile() || st.size !== info.size || st.size > MAX_ASSET) throw Error('Package size mismatch');
  const hash = crypto.createHash('sha256');
  for await (const chunk of fs.createReadStream(file)) hash.update(chunk);
  if (hash.digest('hex') !== info.sha256) throw Error('Package digest mismatch');
}
async function discover(cfg, current, format, signal, fetcher = transfer) {
  if (!cfg.repository) return null;
  const releases = await json(`https://api.github.com/repos/${cfg.repository}/releases?per_page=100`, signal, fetcher);
  if (!Array.isArray(releases) || releases.length > 100) throw Error('Invalid release list');
  const candidates = releases.filter(r => !r.draft && !r.prerelease && typeof r.tag_name === 'string' && r.tag_name.startsWith(cfg.tagPrefix) && (() => { try { return newer(r.tag_name.slice(cfg.tagPrefix.length), current); } catch { return false; } })());
  candidates.sort((a, b) => newer(a.tag_name.slice(cfg.tagPrefix.length), b.tag_name.slice(cfg.tagPrefix.length)) ? -1 : 1);
  if (!candidates.length) return null;
  const tag = candidates[0].tag_name;
  const name = format === 'nsis' ? 'update-windows.json' : 'update-windows-portable.json';
  const info = await json(`https://github.com/${cfg.repository}/releases/download/${tag}/${name}`, signal, fetcher);
  const result = manifest(info, cfg, current, format, tag);
  if (info.version !== tag.slice(cfg.tagPrefix.length)) throw Error('Tag version mismatch');
  return result;
}
function installUpdates(electron, cfg, dependencies = {}) {
  const { app, dialog, Menu } = electron;
  const ready = process.env.DESKTOP_UPDATE_READY_FILE;
  if (ready && path.basename(ready) === 'startup-ready' && path.dirname(ready).startsWith(path.join(app.getPath('temp'), 'desktop-update-'))) {
    const markReady = () => { try { fs.writeFileSync(ready, 'ready', { flag: 'wx' }); } catch {} };
    const window = electron.BrowserWindow?.getAllWindows()[0];
    if (window?.webContents.isLoading()) window.webContents.once('did-finish-load', markReady);
    else markReady();
    delete process.env.DESKTOP_UPDATE_READY_FILE;
  }
  const fetcher = dependencies.transfer || transfer;
  let busy = false, controller, token;
  const cancel = () => { controller?.abort(); token?.cancel(); };
  const message = text => dialog.showMessageBox({ type: 'info', title: 'Application update', message: text });
  async function check(manual = true) {
    if (busy) return;
    if (!cfg.repository) { if (manual) await message('Updates are not configured. A release repository must be assigned by the maintainer.'); return; }
    if (process.platform !== 'win32' || !app.isPackaged) { if (manual) await message('Update installation is available in packaged Windows builds.'); return; }
    busy = true; controller = new AbortController();
    let stage, transaction, committed = false;
    await cleanupStages(app.getPath("temp")).catch(() => {});
    try {
      const portableFile = process.env.PORTABLE_EXECUTABLE_FILE;
      const portable = Boolean(portableFile) || cfg.zipOnly || !fs.existsSync(path.join(process.resourcesPath, 'app-update.yml'));
      const format = portable ? (portableFile ? 'exe' : 'zip') : 'nsis';
      const info = await discover(cfg, app.getVersion(), format, controller.signal, fetcher);
      if (!info) { if (manual) await message('No newer stable desktop release was found.'); return; }
      if ((await dialog.showMessageBox({ type: 'info', title: 'Update available', message: `Version ${info.version} is available. Download now?`, buttons: ['Download', 'Later'], defaultId: 1, cancelId: 1 })).response !== 0) return;
      let downloaded, updater;
      if (!portable) {
        const { NsisUpdater } = dependencies.updater || require('electron-updater');
        const { CancellationToken } = dependencies.builderRuntime || require('builder-util-runtime');
        updater = new NsisUpdater({ provider: 'generic', url: info.assetUrl.slice(0, info.assetUrl.lastIndexOf('/') + 1) });
        updater.autoDownload = false; updater.autoInstallOnAppQuit = false; updater.allowPrerelease = false; updater.allowDowngrade = false;
        updater.installDirectory = path.dirname(process.execPath);
        updater.disableDifferentialDownload = true; updater.disableWebInstaller = true;
        // Pin the 6.8.11 transport adapter: keep NSIS cache/signature/install lifecycle,
        // while enforcing strict metadata/body caps before buffers or files can grow.
        updater.httpExecutor.request = async options => {
          const url = new URL(`${options.protocol || 'https:'}//${options.hostname}${options.path}`);
          if (url.origin + url.pathname !== new URL('latest.yml', info.assetUrl).href) throw Error('Unexpected framework metadata URL');
          return (await fetcher(url.href, MAX_JSON, controller.signal)).toString('utf8');
        };
        updater.httpExecutor.download = async (url, destination, options) => {
          if (url.href !== info.assetUrl) throw Error('Unexpected framework asset URL');
          await fetcher(url.href, info.size, controller.signal, destination);
          await verify(destination, info);
          const digest = crypto.createHash('sha512');
          for await (const chunk of fs.createReadStream(destination)) digest.update(chunk);
          if (digest.digest('base64') !== options.sha512) throw Error('Framework digest mismatch');
          return destination;
        };
        updater.on('error', () => {}); // Failures are handled below without breaking app use.
        const result = await updater.checkForUpdates();
        const files = result?.updateInfo?.files;
        if (result?.updateInfo?.version !== info.version || !Array.isArray(files) || files.length !== 1 || files[0].url !== decodeURIComponent(new URL(info.assetUrl).pathname.split('/').at(-1)) || files[0].size !== info.size || typeof files[0].sha512 !== 'string' || Buffer.from(files[0].sha512, 'base64').length !== 64) throw Error('Framework metadata mismatch');
        token = new CancellationToken();
        controller.signal.addEventListener('abort', () => token.cancel(), { once: true });
        updater.on('download-progress', progress => { if (progress.transferred > info.size || progress.total > info.size) token.cancel(); });
        const deadline = setTimeout(cancel, 10 * 60_000);
        try { [downloaded] = await updater.downloadUpdate(token); } finally { clearTimeout(deadline); }
      } else {
        stage = await fsp.mkdtemp(path.join(app.getPath('temp'), 'desktop-update-'));
        await fsp.writeFile(path.join(stage, 'download-active'), 'active');
        downloaded = path.join(stage, `payload.${format}`);
        await fetcher(info.assetUrl, info.size, controller.signal, downloaded);
      }
      await verify(downloaded, info);
      if (controller.signal.aborted) return;
      if ((await dialog.showMessageBox({ type: 'question', title: 'Install update', message: 'Save your work. Close the application and install the verified update now?', buttons: ['Install and restart', 'Later'], defaultId: 1, cancelId: 1 })).response !== 0) return;
      if (portable) transaction = await (dependencies.preparePortable || preparePortable)({ app, info, downloaded, target: portableFile || process.execPath });
      await flushBeforeInstall(cfg, controller.signal);
      if (controller.signal.aborted) throw Error('Update cancelled before shutdown');
      if (portable) {
        // Synchronous authorization is adjacent to controlled quit: no await can admit another action.
        fs.rmSync(path.join(stage, 'download-active'), { force: true });
        transaction.authorize();
        app.quit();
        committed = true;
      } else {
        committed = true;
        updater.quitAndInstall(false, true);
      }
    } catch (error) {
      if (manual && !controller?.signal.aborted) await message(`Update unavailable: ${error.message}`);
    } finally {
      if (!committed) {
        await transaction?.abort().catch(() => {});
        cfg.installAborted?.();
        if (stage) await fsp.rm(path.join(stage, 'download-active'), { force: true });
        if (stage && !fs.existsSync(path.join(stage, 'active'))) await fsp.rm(stage, { recursive: true, force: true }).catch(() => {});
      }
      busy = false; token = null; controller = null;
    }
  }
  const menu = [{ label: 'Check for updates…', click: () => { void check(true); } }, { label: 'Cancel update download', click: cancel }];
  const existing = Menu.getApplicationMenu();
  const updateMenu = Menu.buildFromTemplate([{ label: 'Updates', submenu: menu }]).items[0];
  if (existing) { existing.append(updateMenu); Menu.setApplicationMenu(existing); }
  else Menu.setApplicationMenu(Menu.buildFromTemplate([{ label: 'Updates', submenu: menu }]));
  app.on('before-quit', cancel);
  const timer = setTimeout(() => { void check(false); }, 8000); timer.unref?.();
  return { check, cancel, menu };
}
async function flushBeforeInstall(cfg, signal) {
  const local = new AbortController();
  const abort = () => local.abort();
  signal?.addEventListener('abort', abort, { once: true });
  let timer;
  try {
    await Promise.race([
      Promise.resolve().then(() => cfg.beforeInstall?.(local.signal)),
      new Promise((_, reject) => {
        const fail = () => reject(Error('Update preparation cancelled or timed out'));
        local.signal.addEventListener('abort', fail, { once: true });
        timer = setTimeout(() => local.abort(), cfg.flushTimeoutMs || 120000);
        if (signal?.aborted) local.abort();
      }),
    ]);
    local.signal.throwIfAborted();
  } finally { clearTimeout(timer); signal?.removeEventListener('abort', abort); }
}
async function cleanupStages(directory, now = Date.now()) {
  const candidates = [];
  for (const item of await fsp.readdir(directory, { withFileTypes: true })) {
    if (!item.isDirectory() || !/^desktop-update-[A-Za-z0-9]+$/.test(item.name)) continue;
    const dir = path.join(directory, item.name);
    const st = await fsp.stat(dir);
    // Never touch another active transaction. Helper removes this marker on every completion.
    if ((fs.existsSync(path.join(dir, 'active')) || fs.existsSync(path.join(dir, 'download-active'))) && now - st.mtimeMs < 15 * 60000) continue;
    candidates.push({ dir, time: st.mtimeMs });
  }
  candidates.sort((a,b) => b.time - a.time);
  let retained = false;
  for (let i = 0; i < candidates.length; i++) {
    // At most one recovery backup, for no longer than seven days. Others are abandoned.
    const item = candidates[i];
    if (retained || now - item.time > 7 * 86400000 || !fs.existsSync(path.join(item.dir, 'result.txt'))) await fsp.rm(item.dir, { recursive: true, force: true });
    else retained = true;
  }
}
async function preparePortable({ app, info, downloaded, target }) {
  // Always use the outer portable file; process.execPath is a temporary extracted runtime in that mode.
  if (!path.win32.isAbsolute(target) || path.win32.extname(target).toLowerCase() !== '.exe' || /[\x00-\x1f]/.test(target)) throw Error('Invalid current application path');
  if (process.env.PORTABLE_EXECUTABLE_FILE && path.resolve(target) === path.resolve(process.execPath)) throw Error('Cannot update the temporary portable runtime');
  const stage = path.dirname(downloaded);
  const request = { target, payload: downloaded, parentPid: process.pid, format: info.format, size: info.size, sha256: info.sha256, ready: path.join(stage, 'ready'), proceed: path.join(stage, 'proceed'), applicationId: info.applicationId };
  await fsp.copyFile(path.join(__dirname, 'runtime-root-files.json'), path.join(stage, 'runtime-root-files.json'));
  await fsp.copyFile(path.join(__dirname, 'portable-helper.ps1'), path.join(stage, 'helper.ps1'));
  await fsp.writeFile(path.join(stage, 'request.json'), JSON.stringify(request), { flag: 'wx' });
  const executable = path.join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'WindowsPowerShell', 'v1.0', 'powershell.exe');
  const child = spawn(executable, ['-NoLogo', '-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', path.join(stage, 'helper.ps1'), '-RequestFile', path.join(stage, 'request.json')], { detached: true, windowsHide: true, stdio: 'ignore' });
  let failed, exited = false;
  child.on('error', e => { failed = e; }); child.on('exit', () => { exited = true; }); child.unref();
  const alive = () => { if (failed) throw failed; if (exited || child.exitCode !== null || !child.pid) throw Error('Portable helper exited'); process.kill(child.pid, 0); };
  const abort = async () => {
    await fsp.writeFile(path.join(stage, 'cancel'), 'cancel').catch(() => {});
    // Wait for acknowledgement; never kill or delete files under an active helper.
    for (let i = 0; i < 100 && !exited && !failed; i++) await new Promise(resolve => setTimeout(resolve, 100));
    if (!exited && !failed) throw Error('Portable helper cancellation acknowledgement pending');
  };
  for (let i = 0; i < 300; i++) {
    alive();
    if (fs.existsSync(request.ready)) return {
      authorize() { alive(); if (!fs.existsSync(request.ready) || fs.existsSync(path.join(stage, 'cancel'))) throw Error('Portable helper is no longer ready'); fs.writeFileSync(request.proceed, 'go', { flag: 'wx' }); },
      abort,
    };
    await new Promise(resolve => setTimeout(resolve, 100));
  }
  await abort();
  throw Error('Portable helper did not pass preflight. The application will stay open.');
}
module.exports = { installUpdates, manifest, newer, pinned, verify, discover, transfer, MAX_JSON, MAX_ASSET, flushBeforeInstall, cleanupStages };
