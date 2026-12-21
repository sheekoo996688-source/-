const { app, BrowserWindow, session, dialog } = require('electron');
const path = require('path');
const fs = require('fs');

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
      spellcheck: false
    }
  });

  win.loadFile('Horizon_ERP.html');

  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));

  // Handle file downloads (backup, export, etc.)
  win.webContents.session.on('will-download', (event, item, webContents) => {
    const fileName = item.getFilename();
    const downloadsPath = app.getPath('downloads');
    let savePath = path.join(downloadsPath, fileName);

    // Avoid overwriting: append counter if file exists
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
}

app.whenReady().then(() => {
  createWindow();

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
