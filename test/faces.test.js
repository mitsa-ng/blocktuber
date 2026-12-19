import { test } from 'node:test';
import assert from 'node:assert/strict';
import { defaultFaceConfig, buildFacePatch, createExpression } from '../src/faces.js';

function skin() {
  const data = new Uint8ClampedArray(64 * 64 * 4);
  for (let y = 0; y < 64; y++) for (let x = 0; x < 64; x++) data.set([x, y, 7, 255], (y * 64 + x) * 4);
  return data;
}
const px = (p, i) => [...p.slice(i * 4, i * 4 + 4)];

test('default config layout', () => {
  const c = defaultFaceConfig();
  assert.deepEqual(c.eyeR, [33, 34]);
  assert.deepEqual(c.eyeL, [37, 38]);
  assert.deepEqual(c.mouth, [51, 52]);
  assert.equal(c.lidColor, null);
});

test('null when nothing active', () => {
  assert.equal(buildFacePatch(skin(), defaultFaceConfig(), { blinkL: false, blinkR: false, mouth: false }), null);
});

test('patch pixels: lid from pixel above, mouth colour, untouched alpha 0', () => {
  const c = defaultFaceConfig();
  const p = buildFacePatch(skin(), c, { blinkL: true, blinkR: false, mouth: true });
  assert.equal(p.length, 256);
  // eyeL index 37 = (x5,y4); above = skin (13, 11)
  assert.deepEqual(px(p, 37), [13, 11, 7, 255]);
  assert.deepEqual(px(p, 33), [0, 0, 0, 0]);
  assert.deepEqual(px(p, 51), [...c.mouthColor, 255]);
  assert.deepEqual(px(p, 0), [0, 0, 0, 0]);
});

test('explicit lidColor wins', () => {
  const c = { ...defaultFaceConfig(), lidColor: [1, 2, 3] };
  const p = buildFacePatch(skin(), c, { blinkL: false, blinkR: true, mouth: false });
  assert.deepEqual(px(p, 34), [1, 2, 3, 255]);
});

test('expression hysteresis', () => {
  const e = createExpression();
  const r = (v) => e({ blinkL: v, blinkR: 0, mouth: 0 }).blinkL;
  assert.equal(r(0.5), false);
  assert.equal(r(0.7), true);
  assert.equal(r(0.5), true);
  assert.equal(r(0.3), false);
  assert.equal(r(0.5), false);
});
