import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { WebSocketServer } from 'ws';

const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json', '.wasm': 'application/wasm',
  '.png': 'image/png', '.task': 'application/octet-stream',
};
const PREFIXES = ['/src/', '/models/', '/node_modules/three/', '/node_modules/@mediapipe/tasks-vision/', '/node_modules/lil-gui/'];

// Mojang's API sends no CORS headers, so the page cannot call it directly.
async function playerSkin(name, fetch) {
  const get = (url) => fetch(url, { signal: AbortSignal.timeout(8000) });
  const profile = await get(`https://api.mojang.com/users/profiles/minecraft/${name}`);
  if (profile.status === 404 || profile.status === 204) return null;
  if (!profile.ok) throw new Error(`profile lookup failed: ${profile.status}`);
  const { id } = await profile.json();
  if (!/^[0-9a-f]{32}$/.test(id)) throw new Error('unexpected profile id');
  const session = await get(`https://sessionserver.mojang.com/session/minecraft/profile/${id}`);
  if (!session.ok) throw new Error(`session lookup failed: ${session.status}`);
  const prop = (await session.json()).properties?.find((p) => p.name === 'textures');
  const skin = prop && JSON.parse(Buffer.from(prop.value, 'base64')).textures?.SKIN?.url;
  if (!skin) return null;
  const url = new URL(skin);
  if (url.hostname !== 'textures.minecraft.net') throw new Error('unexpected texture host');
  url.protocol = 'https:';
  const png = await get(url);
  if (!png.ok) throw new Error(`texture download failed: ${png.status}`);
  const body = Buffer.from(await png.arrayBuffer());
  if (body.length > 1 << 20) throw new Error('texture too large');
  return body;
}

export function createServer({ root, port = 0, host = '127.0.0.1', fetch = globalThis.fetch }) {
  root = path.resolve(root);
  let boundPort = port;
  const hostOk = (h) => h === `127.0.0.1:${boundPort}` || h === `localhost:${boundPort}`;
  const originOk = (o) => o === `http://127.0.0.1:${boundPort}` || o === `http://localhost:${boundPort}`;
  const end = (res, code, msg) => { res.writeHead(code, { 'Content-Type': 'text/plain', 'Cache-Control': 'no-store' }); res.end(msg); };

  const server = http.createServer((req, res) => {
    if (!hostOk(req.headers.host)) return end(res, 403, 'bad host');
    if (req.method !== 'GET' && req.method !== 'HEAD') { res.setHeader('Allow', 'GET, HEAD'); return end(res, 405, 'method not allowed'); }
    let p;
    try { p = decodeURIComponent((req.url || '').split(/[?#]/)[0]); } catch { return end(res, 400, 'bad request'); }
    if (!p.startsWith('/') || p.includes('\0') || p.includes('\\')) return end(res, 400, 'bad request');
    if (p.split('/').some((s) => s === '..' || s === '.')) return end(res, 403, 'forbidden');
    const player = /^\/skin\/([A-Za-z0-9_]{1,16})$/.exec(p);
    if (player) {
      return void playerSkin(player[1], fetch).then((png) => {
        if (!png) return end(res, 404, `No skin found for the player "${player[1]}". Check the spelling.`);
        res.writeHead(200, { 'Content-Type': 'image/png', 'Content-Length': png.length, 'Cache-Control': 'no-store' });
        res.end(req.method === 'HEAD' ? undefined : png);
      }, () => end(res, 502, 'Could not reach the skin servers. Check your internet connection and try again.'));
    }
    if (p === '/') p = '/index.html';
    if (p !== '/index.html' && !PREFIXES.some((x) => p.startsWith(x))) return end(res, 404, 'not found');
    const file = path.join(root, p);
    if (!file.startsWith(root + path.sep)) return end(res, 403, 'forbidden');
    fs.stat(file, (err, st) => {
      if (err || !st.isFile()) return end(res, 404, 'not found');
      res.writeHead(200, {
        'Content-Type': MIME[path.extname(file).toLowerCase()] || 'application/octet-stream',
        'Content-Length': st.size, 'Cache-Control': 'no-store',
      });
      if (req.method === 'HEAD') return res.end();
      const s = fs.createReadStream(file);
      s.on('error', () => res.destroy());
      s.pipe(res);
    });
  });

  const wss = new WebSocketServer({ noServer: true, maxPayload: 1 << 20 });
  const sticky = new Map();
  wss.on('connection', (ws) => {
    for (const m of sticky.values()) ws.send(m);
    ws.on('error', () => ws.terminate());
    ws.on('message', (data, isBinary) => {
      if (isBinary) return;
      const text = data.toString();
      try {
        const o = JSON.parse(text);
        if (o && typeof o === 'object' && o.sticky === true && typeof o.type === 'string') sticky.set(o.type, text);
      } catch { /* not JSON: forward only */ }
      for (const c of wss.clients) if (c !== ws && c.readyState === 1) c.send(text);
    });
  });
  server.on('upgrade', (req, socket, head) => {
    socket.on('error', () => {});
    const url = (req.url || '').split(/[?#]/)[0];
    if (url !== '/relay') return socket.destroy();
    if (!hostOk(req.headers.host) || !originOk(req.headers.origin)) {
      socket.end('HTTP/1.1 403 Forbidden\r\nConnection: close\r\nContent-Length: 0\r\n\r\n');
      return;
    }
    wss.handleUpgrade(req, socket, head, (ws) => wss.emit('connection', ws, req));
  });

  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, host, () => {
      boundPort = server.address().port;
      resolve({
        port: boundPort,
        close: () => new Promise((done) => {
          for (const c of wss.clients) c.terminate();
          wss.close();
          server.close(() => done());
          server.closeAllConnections();
        }),
      });
    });
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const { port } = await createServer({ root: path.dirname(fileURLToPath(import.meta.url)), port: Number(process.env.PORT) || 8765 });
  console.log(`http://127.0.0.1:${port}/`);
  console.log(`http://127.0.0.1:${port}/?overlay`);
}
