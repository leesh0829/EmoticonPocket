const fs = require('node:fs/promises');
const path = require('node:path');
const { inventory, render } = require('./owned-files.cjs');
module.exports = async context => {
  if (context.electronPlatformName !== 'win32') return;
  const owned = await inventory(context.appOutDir);
  // electron-builder may add this NSIS-owned file after afterPack.
  if (!owned.files.includes('resources/app-update.yml')) owned.files.push('resources/app-update.yml');
  owned.files.sort();
  const folder = path.join(context.packager.projectDir, 'windows-installer/generated');
  await fs.mkdir(folder, { recursive: true });
  await fs.writeFile(path.join(folder, 'owned-files.nsh'), '\uFEFF'+render(owned), 'utf8');
};
