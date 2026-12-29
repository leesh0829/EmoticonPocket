const { contextBridge, ipcRenderer } = require('electron');

async function invoke(channel, ...args) {
  const result = await ipcRenderer.invoke(channel, ...args);
  if (!result.ok) throw new Error(result.error);
  return result.value;
}

contextBridge.exposeInMainWorld('quick', {
  list: () => invoke('quick:list'),
  copy: id => invoke('quick:copy', id),
  use: id => invoke('quick:use', id),
  hide: () => invoke('quick:hide'),
  library: () => invoke('quick:library'),
  drag: id => ipcRenderer.send('quick:drag', id),
  dragEnd: () => ipcRenderer.send('quick:drag-end'),
  onOpened: callback => ipcRenderer.on('quick:opened', () => callback()),
  onError: callback => ipcRenderer.on('quick:error', (_event, message) => callback(message)),
});
