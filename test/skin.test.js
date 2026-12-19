import test from 'node:test';
import assert from 'node:assert/strict';
import { normalizeSkin, defaultSkin } from '../src/skin.js';

const px = (d, x, y, w = 64) => [...d.slice((y * w + x) * 4, (y * w + x) * 4 + 4)];

function legacy() {
  const data = new Uint8ClampedArray(64 * 32 * 4);
  for (let y = 0; y < 32; y++) for (let x = 0; x < 64; x++) data.set([x, y, 7, 255], (y * 64 + x) * 4);
  return { width: 64, height: 32, data };
}

test('64x32 converts to 64x64 with mirrored left limbs', () => {
  const s = normalizeSkin(legacy());
  assert.equal(s.data.length, 64 * 64 * 4);
  assert.equal(s.slim, false);
  assert.deepEqual(px(s.data, 5, 20), [5, 20, 7, 255]); // original kept
  // right leg front (x 4..7, y 20) mirrors into left leg front (x 20..23, y 52)
  assert.deepEqual(px(s.data, 23, 52), [4, 20, 7, 255]);
  assert.deepEqual(px(s.data, 20, 52), [7, 20, 7, 255]);
  // right leg's right face (x 0..3) lands in the left leg's left face slot (x 24..27), flipped
  assert.deepEqual(px(s.data, 27, 52), [0, 20, 7, 255]);
  // right arm front (x 44, y 20) mirrors to left arm front (x 32+4+3=39, y 52)
  assert.deepEqual(px(s.data, 39, 52), [44, 20, 7, 255]);
  assert.deepEqual(px(s.data, 0, 40), [0, 0, 0, 0]); // overlay stays empty
});

test('slim detection uses pixel (54,20)', () => {
  const d = new Uint8ClampedArray(64 * 64 * 4).fill(255);
  assert.equal(normalizeSkin({ width: 64, height: 64, data: d }).slim, false);
  d[(20 * 64 + 54) * 4 + 3] = 0;
  assert.equal(normalizeSkin({ width: 64, height: 64, data: d }).slim, true);
});

test('invalid sizes throw', () => {
  assert.throws(() => normalizeSkin({ width: 32, height: 32, data: new Uint8ClampedArray(32 * 32 * 4) }), /64x64/);
  assert.throws(() => normalizeSkin({ width: 64, height: 64, data: new Uint8ClampedArray(10) }), /pixel data/);
});

test('defaultSkin shape, face rows 4 and 6', () => {
  const s = defaultSkin();
  assert.equal(s.slim, false);
  assert.equal(s.data.length, 64 * 64 * 4);
  assert.equal(normalizeSkin({ width: 64, height: 64, data: s.data }).slim, false);
  const face = (i) => px(s.data, 8 + (i % 8), 8 + (i >> 3));
  assert.notDeepEqual(face(4 * 8 + 1), face(4 * 8 + 3)); // eye differs from skin
  assert.deepEqual(face(4 * 8 + 1), face(4 * 8 + 6));
  assert.notDeepEqual(face(6 * 8 + 3), face(6 * 8 + 0)); // mouth
  assert.equal(px(s.data, 40, 40)[3], 0); // overlay transparent
});
