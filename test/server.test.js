import test, { before, after } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import http from 'node:http';
import { WebSocket } from 'ws';
import { createServer } from '../server.js';

let dir, srv, base;
const clients = [];

before(async () => {
  dir = fs.mkdtempSync(path.join(os.tmpdir(), 'bt-'));
  for (const [f, c] of Object.entries({
    'index.html': '<h1>hi</h1>', 'src/a.js': 'export {}', 'models/m.wasm': '\0asm',
    'package.json': '{"secret":1}', '.gitignore': 'x', 'node_modules/ws/package.json': '{}',
  })) { fs.mkdirSync(path.dirname(path.join(dir, f)), { recursive: true }); fs.writeFileSync(path.join(dir, f), c); }
  srv = await createServer({ root: dir });
  base = `http://127.0.0.1:${srv.port}`;
});
after(async () => { clients.forEach((c) => c.terminate()); await srv.close(); fs.rmSync(dir, { recursive: true, force: true }); });

const rawGet = (p, headers = {}, method = 'GET') => new Promise((resolve, reject) => {
  http.request({ host: '127.0.0.1', port: srv.port, path: p, method, headers, agent: false }, (res) => {
    let b = ''; res.on('data', (d) => (b += d)); res.on('end', () => resolve({ status: res.statusCode, body: b }));
  }).on('error', reject).end();
});
const open = (origin = base) => new Promise((resolve, reject) => {
  const ws = new WebSocket(`ws://127.0.0.1:${srv.port}/relay`, origin === null ? {} : { origin });
  clients.push(ws);
  const msgs = []; ws.on('message', (d) => msgs.push(d.toString()));
  ws.on('open', () => resolve({ ws, msgs }));
  ws.on('error', reject);
});
const wait = (ms = 100) => new Promise((r) => setTimeout(r, ms));

test('serves allowlisted files with MIME', async () => {
  const r = await fetch(`${base}/src/a.js`);
  assert.equal(r.status, 200);
  assert.match(r.headers.get('content-type'), /^text\/javascript/);
  assert.equal(r.headers.get('cache-control'), 'no-store');
  assert.equal((await fetch(`${base}/models/m.wasm`)).headers.get('content-type'), 'application/wasm');
  assert.equal(await (await fetch(`${base}/`)).text(), '<h1>hi</h1>');
});

test('404 outside allowlist even when file exists', async () => {
  for (const p of ['/package.json', '/.gitignore', '/node_modules/ws/package.json']) {
    assert.equal((await fetch(base + p)).status, 404, p);
  }
});

test('traversal does not leak package.json', async () => {
  for (const p of ['/src/../package.json', '/src/%2e%2e/package.json', '/src/..%2fpackage.json', '/src/%5c..%5cpackage.json', '/src/a%00.js']) {
    const r = await rawGet(p);
    assert.ok([400, 403, 404].includes(r.status), `${p} -> ${r.status}`);
    assert.ok(!r.body.includes('secret'));
  }
  assert.equal((await rawGet('/src/%zz')).status, 400);
});

test('POST is 405, bad Host rejected', async () => {
  assert.equal((await rawGet('/', {}, 'POST')).status, 405);
  assert.equal((await rawGet('/', { Host: 'evil.example' })).status, 403);
});

test('relay forwards to others, not back to sender', async () => {
  const a = await open(), b = await open();
  a.ws.send('{"type":"x","n":1}');
  await wait();
  assert.deepEqual(b.msgs, ['{"type":"x","n":1}']);
  assert.deepEqual(a.msgs, []);
});

test('sticky message replays to late joiner', async () => {
  const a = await open();
  a.ws.send('{"type":"cfg","sticky":true,"v":2}');
  await wait();
  const late = await open();
  await wait();
  assert.ok(late.msgs.includes('{"type":"cfg","sticky":true,"v":2}'));
});

test('wrong or missing Origin rejected', async () => {
  for (const origin of ['http://evil.example', null]) {
    await assert.rejects(open(origin), /403|Unexpected server response/);
  }
});

test('oversized message closes the connection', async () => {
  const a = await open();
  const closed = new Promise((r) => a.ws.on('close', (code) => r(code)));
  a.ws.send('x'.repeat(2 << 20));
  // 1006 when the server drops the socket before the client finishes writing 2 MiB
  assert.ok([1009, 1006].includes(await closed));
});
