const { contextBridge, ipcRenderer, webUtils } = require('electron');

async function invoke(channel, ...args) {
  const result = await ipcRenderer.invoke(channel, ...args);
  if (!result.ok) throw new Error(result.error);
  return result.value;
}

contextBridge.exposeInMainWorld('pocket', {
  list: () => invoke('library:list'),
  importFiles: pack => invoke('library:files', pack),
  importFolder: () => invoke('library:folder'),
  importDrop: (files, pack) => invoke('library:drop', files.map(file => webUtils.getPathForFile(file)), pack),
  createPack: name => invoke('pack:create', name),
  renamePack: (id, name) => invoke('pack:rename', id, name),
  setPackCover: (packId, stickerId) => invoke('pack:cover', packId, stickerId),
  renameSticker: (id, name) => invoke('sticker:rename', id, name),
  favorite: id => invoke('sticker:favorite', id),
  deleteSticker: id => invoke('sticker:delete', id),
  copy: id => invoke('sticker:copy', id),
  export: id => invoke('sticker:export', id),
  pin: value => invoke('window:pin', value),
  quickStatus: () => invoke('quick:status'),
  quickShortcut: accelerator => invoke('quick:shortcut', accelerator),
  openQuick: () => invoke('quick:open'),
  quit: () => invoke('app:quit'),
  drag: id => ipcRenderer.send('sticker:drag', id),
  onDragError: callback => ipcRenderer.on('drag:error', (_event, message) => callback(message)),
});
