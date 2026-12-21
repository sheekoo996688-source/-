const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('horizonSync', {
  findBackups: () => ipcRenderer.invoke('sync:findBackups'),
  readBackup: (path) => ipcRenderer.invoke('sync:readBackup', path),
  onDownloadComplete: (callback) => {
    ipcRenderer.on('download-complete', (event, path) => callback(path));
  }
});

contextBridge.exposeInMainWorld('horizonLogo', {
  chooseLogo: () => ipcRenderer.invoke('logo:choose')
});
