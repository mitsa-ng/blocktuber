import { app, BrowserWindow, session, systemPreferences } from 'electron';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createServer } from '../server.js';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
let server;

async function startServer() {
  try { return await createServer({ root, port: 8765 }); }
  catch (e) { if (e.code !== 'EADDRINUSE') throw e; return createServer({ root, port: 0 }); }
}

app.whenReady().then(async () => {
  server = await startServer();
  const origin = `http://127.0.0.1:${server.port}`;
  const sameOrigin = (u) => { try { return new URL(u).origin === origin; } catch { return false; } };

  const ses = session.defaultSession;
  ses.setPermissionRequestHandler((_wc, permission, cb, details) => cb(permission === 'media' && sameOrigin(details.requestingUrl)));
  ses.setPermissionCheckHandler((_wc, permission, requestingOrigin) => permission === 'media' && requestingOrigin === origin);

  // fake devices (automated runs) never touch real hardware, so there is nothing to ask for
  if (process.platform === 'darwin' && !app.commandLine.hasSwitch('use-fake-device-for-media-stream')) {
    for (const t of ['camera', 'microphone']) await systemPreferences.askForMediaAccess(t).catch(() => false);
  }

  const win = new BrowserWindow({
    width: 1100, height: 720, backgroundColor: '#000000', title: 'BlockTuber',
    webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  win.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  win.webContents.on('will-navigate', (e, url) => { if (!sameOrigin(url)) e.preventDefault(); });
  win.loadURL(`${origin}/`);
});

app.on('window-all-closed', () => app.quit());
app.on('will-quit', () => { server?.close(); });
