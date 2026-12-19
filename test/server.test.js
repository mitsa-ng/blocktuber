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

test('player skin proxy: found, unknown player, bad name, hostile texture host, upstream down', async () => {
  const textures = (url) => Buffer.from(JSON.stringify({ textures: url ? { SKIN: { url } } : {} })).toString('base64');
  const json = (o, status = 200) => new Response(JSON.stringify(o), { status });
  const calls = [];
  const fake = async (url) => {
    url = String(url); calls.push(url);
    if (url.includes('/minecraft/Down')) throw new Error('offline');
    if (url.includes('/minecraft/Nobody')) return new Response('', { status: 404 });
    if (url.includes('/users/profiles/minecraft/')) return json({ id: (url.endsWith('Evil') ? 'e' : url.endsWith('Plain') ? 'd' : 'a').repeat(32) });
    if (url.includes('/session/')) {
      return json({ properties: [{ name: 'textures', value: textures(
        url.endsWith('e'.repeat(32)) ? 'http://127.0.0.1:1/internal' : url.endsWith('d'.repeat(32)) ? null : 'http://textures.minecraft.net/texture/abc') }] });
    }
    return new Response('PNGDATA');
  };
  const s = await createServer({ root: dir, fetch: fake });
  try {
    const get = (p) => fetch(`http://127.0.0.1:${s.port}${p}`);
    const ok = await get('/skin/Some_Player1');
    assert.equal(ok.status, 200);
    assert.equal(ok.headers.get('content-type'), 'image/png');
    assert.equal(await ok.text(), 'PNGDATA');
    assert.equal(calls.at(-1), 'https://textures.minecraft.net/texture/abc');
    assert.equal((await get('/skin/Nobody')).status, 404);
    assert.equal((await get('/skin/Plain')).status, 404);
    assert.equal((await get('/skin/Down')).status, 502);
    calls.length = 0;
    assert.equal((await get('/skin/Evil')).status, 502);
    assert.ok(!calls.some((u) => u.includes('127.0.0.1')), 'must not fetch a non-Mojang texture host');
    calls.length = 0;
    for (const bad of ['/skin/has-dash', '/skin/' + 'x'.repeat(17), '/skin/a/b', '/skin/']) assert.equal((await get(bad)).status, 404);
    assert.equal(calls.length, 0, 'invalid names never reach the network');
  } finally { await s.close(); }
});
