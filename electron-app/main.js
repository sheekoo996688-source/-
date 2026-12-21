const { app, BrowserWindow, session, dialog, ipcMain } = require('electron');
const path = require('path');
const fs = require('fs');

function findBackupFiles() {
  const downloadsPath = app.getPath('downloads');
  try {
    const files = fs.readdirSync(downloadsPath)
      .filter(f => /^Horizon_.*\.json$/i.test(f))
      .map(f => ({
        name: f,
        path: path.join(downloadsPath, f),
        mtime: fs.statSync(path.join(downloadsPath, f)).mtimeMs
      }))
      .sort((a, b) => b.mtime - a.mtime);
    return files;
  } catch (e) {
    return [];
  }
}

function createWindow() {
  const win = new BrowserWindow({
    width: 1400,
    height: 900,
    minWidth: 1024,
    minHeight: 768,
    title: 'Horizon ERP',
    backgroundColor: '#f4f6f9',
    webPreferences: {
      nodeIntegration: false,
      contextIsolation: true,
      spellcheck: false,
      preload: path.join(__dirname, 'preload.js')
    }
  });

  win.loadFile('Horizon_ERP.html');

  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));

  // Handle file downloads (backup, export, etc.)
  win.webContents.session.on('will-download', (event, item, webContents) => {
    const fileName = item.getFilename();
    const downloadsPath = app.getPath('downloads');
    let savePath = path.join(downloadsPath, fileName);

    const ext = path.extname(fileName);
    const base = path.basename(fileName, ext);
    let counter = 1;
    while (fs.existsSync(savePath)) {
      savePath = path.join(downloadsPath, `${base} (${counter})${ext}`);
      counter++;
    }

    item.setSavePath(savePath);

    item.on('done', (e, state) => {
      if (state === 'completed') {
        win.webContents.send('download-complete', savePath);
      }
    });
  });

  // Notify renderer about available backups after window loads
  win.webContents.on('did-finish-load', () => {
    const backups = findBackupFiles();
    if (backups.length > 0) {
      win.webContents.send('backups-available', backups);
    }
  });
}

ipcMain.handle('sync:findBackups', () => {
  return findBackupFiles();
});

ipcMain.handle('sync:readBackup', async (event, filePath) => {
  try {
    const content = await fs.promises.readFile(filePath, 'utf8');
    return { success: true, content };
  } catch (e) {
    return { success: false, error: e.message };
  }
});

const logoMimeTypes = {
  '.bmp': 'image/bmp',
  '.gif': 'image/gif',
  '.ico': 'image/x-icon',
  '.jpeg': 'image/jpeg',
  '.jpg': 'image/jpeg',
  '.png': 'image/png',
  '.svg': 'image/svg+xml',
  '.webp': 'image/webp'
};

ipcMain.handle('logo:choose', async () => {
  try {
    const result = await dialog.showOpenDialog({
      title: 'اختيار الشعار',
      properties: ['openFile'],
      filters: [{
        name: 'Images',
        extensions: ['bmp', 'gif', 'ico', 'jpeg', 'jpg', 'png', 'svg', 'webp']
      }]
    });
    if (result.canceled || result.filePaths.length === 0) {
      return { canceled: true };
    }
    const filePath = result.filePaths[0];
    const data = await fs.promises.readFile(filePath);
    const mimeType = logoMimeTypes[path.extname(filePath).toLowerCase()] || 'application/octet-stream';
    return { dataUrl: `data:${mimeType};base64,${data.toString('base64')}` };
  } catch (e) {
    return { error: e.message };
  }
});

app.whenReady().then(() => {
  createWindow();

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
