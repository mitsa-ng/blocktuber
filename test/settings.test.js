import { test } from 'node:test';
import assert from 'node:assert/strict';
import { DEFAULTS, mergeSettings, loadSettings, saveSettings, exportSettings, importSettings } from '../src/settings.js';
import { defaultFaceConfig } from '../src/faces.js';

test('defaults for garbage input', () => {
  for (const g of [null, undefined, 5, 'x', [], { background: 3 }]) assert.deepEqual(mergeSettings(g), DEFAULTS);
});

test('drops unknown keys, repairs types/enums/ranges', () => {
  const s = mergeSettings({
    evil: 1, mirror: 'yes', smoothing: NaN, headGain: 99, micGain: -4, mouthSource: 'x',
    background: { mode: 'video', color: 'red', extra: 1 }, camera: { fov: 1e9, distance: Infinity }, slim: 'no',
    nametag: { text: 5, visible: true },
  });
  assert.equal(s.evil, undefined);
  assert.equal(s.mirror, true);
  assert.equal(s.smoothing, DEFAULTS.smoothing);
  assert.equal(s.headGain, 3);
  assert.equal(s.micGain, 0);
  assert.equal(s.mouthSource, 'face');
  assert.deepEqual(s.background, DEFAULTS.background);
  assert.equal(s.camera.fov, 90);
  assert.equal(s.camera.distance, 90);
  assert.equal(s.slim, null);
  assert.deepEqual(s.nametag, { text: '', visible: true });
});

test('faces validation', () => {
  assert.equal(mergeSettings({ faces: 'x' }).faces, null);
  const f = mergeSettings({ faces: { eyeL: [1, 64], eyeR: [2.5], mouth: [10], lidColor: [1, 2, 300], mouthColor: [1, 2, 3] } }).faces;
  const d = defaultFaceConfig();
  assert.deepEqual(f.eyeL, d.eyeL);
  assert.deepEqual(f.eyeR, d.eyeR);
  assert.deepEqual(f.mouth, [10]);
  assert.equal(f.lidColor, null);
  assert.deepEqual(f.mouthColor, [1, 2, 3]);
  assert.equal(mergeSettings({ slim: true }).slim, true);
});

test('export -> import round-trips; bad JSON throws', () => {
  const s = mergeSettings({ mirror: false, slim: false, background: { mode: 'color', color: '#12aBcd' }, faces: defaultFaceConfig() });
  assert.deepEqual(importSettings(exportSettings(s)), s);
  assert.throws(() => importSettings('{nope'));
  assert.deepEqual(importSettings('[1]'), DEFAULTS);
});

test('storage: round trip, throwing and garbage storage', () => {
  const m = new Map();
  const st = { getItem: (k) => m.get(k) ?? null, setItem: (k, v) => m.set(k, v) };
  saveSettings({ mirror: false }, st);
  assert.equal(loadSettings(st).mirror, false);
  const bad = { getItem() { throw new Error('x'); }, setItem() { throw new Error('x'); } };
  assert.deepEqual(loadSettings(bad), DEFAULTS);
  assert.doesNotThrow(() => saveSettings(DEFAULTS, bad));
  assert.deepEqual(loadSettings({ getItem: () => '}{garbage' }), DEFAULTS);
  assert.deepEqual(loadSettings({ getItem: () => null }), DEFAULTS);
});
