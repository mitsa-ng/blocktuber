import test from 'node:test';
import assert from 'node:assert/strict';
import * as THREE from 'three';
import { createAvatar } from '../src/model.js';
import { defaultSkin } from '../src/skin.js';
import { neutralRig } from '../src/rig.js';

const meshes = (part, layer = 'base') => part.children.filter((c) => c.isMesh && c.userData.layer === layer);
const texData = (a) => meshes(a.parts.head)[0].material.map.image.data;
const pix = (d, x, y) => [...d.slice((y * 64 + x) * 4, (y * 64 + x) * 4 + 4)];

test('avatar is 32 tall with feet at y=0', () => {
  const a = createAvatar();
  a.root.updateMatrixWorld(true);
  const box = new THREE.Box3();
  for (const p of Object.values(a.parts)) for (const m of meshes(p)) box.expandByObject(m);
  assert.ok(Math.abs(box.min.y) < 1e-6);
  assert.ok(Math.abs(box.max.y - 32) < 1e-6);
});

test('applyRig sets pivot rotations', () => {
  const a = createAvatar();
  const r = neutralRig();
  Object.assign(r, { head: { yaw: 0.1, pitch: 0.2, roll: 0.3 }, body: { yaw: 0.4, roll: 0.5 }, armL: { x: -1, z: 0.6 }, armR: { x: -2, z: -0.7 }, legL: { x: 0.8 }, legR: { x: -0.9 } });
  a.applyRig(r);
  const { head, body, armL, armR, legL, legR } = a.parts;
  assert.deepEqual([head.rotation.x, head.rotation.y, head.rotation.z], [0.2, 0.1, 0.3]);
  assert.deepEqual([body.rotation.y, body.rotation.z], [0.4, 0.5]);
  assert.deepEqual([armL.rotation.x, armL.rotation.z, armR.rotation.x, armR.rotation.z], [-1, 0.6, -2, -0.7]);
  assert.deepEqual([legL.rotation.x, legR.rotation.x], [0.8, -0.9]);
  assert.ok(armL.position.x > 0 && legL.position.x > 0);
});

test('setFacePatch writes head-front pixels, no-ops on same patch, null restores', () => {
  const a = createAvatar();
  const d = texData(a);
  const before = pix(d, 8 + 3, 8 + 2);
  const patch = new Uint8ClampedArray(256);
  patch.set([1, 2, 3, 255], (2 * 8 + 3) * 4);
  a.setFacePatch(patch);
  assert.deepEqual(pix(d, 11, 10), [1, 2, 3, 255]);
  assert.deepEqual(pix(d, 12, 10), pix(defaultSkin().data, 12, 10)); // alpha 0 keeps skin
  const v = meshes(a.parts.head)[0].material.map.version;
  a.setFacePatch(patch.slice());
  assert.equal(meshes(a.parts.head)[0].material.map.version, v);
  a.setFacePatch(null);
  assert.deepEqual(pix(d, 11, 10), before);
});

test('slim switch changes arm width', () => {
  const a = createAvatar();
  const w = () => meshes(a.parts.armL)[0].geometry.parameters.width;
  assert.equal(w(), 4);
  a.setSkin({ data: defaultSkin().data, slim: true });
  assert.equal(w(), 3);
  assert.equal(meshes(a.parts.armR, 'outer')[0].geometry.parameters.width, 3.5);
  assert.equal(a.parts.armL.position.x, 5.5);
  a.setSkin({ data: defaultSkin().data, slim: false });
  assert.equal(w(), 4);
});

test('head-front UVs cover skin x 8..16, y 8..16 and are not flipped', () => {
  const a = createAvatar();
  const g = meshes(a.parts.head)[0].geometry;
  const { position: p, normal: n, uv } = g.attributes;
  for (let i = 0; i < p.count; i++) {
    if (n.getZ(i) < 0.5) continue;
    const x = uv.getX(i) * 64, y = uv.getY(i) * 64; // y = skin row (unflipped DataTexture)
    assert.ok(x === 8 || x === 16);
    assert.ok(y === 8 || y === 16);
    assert.equal(x === 16, p.getX(i) > 0); // +X is image right
    assert.equal(y === 8, p.getY(i) > 0); // top of face is the top skin row
  }
  // bottom face: front edge on the top row of its region (skin x 16..24, y 0..8)
  for (let i = 0; i < p.count; i++) {
    if (n.getY(i) > -0.5) continue;
    assert.equal(uv.getY(i) * 64 === 0, p.getZ(i) > 0);
  }
});

test('setCape toggles visibility and validates size', () => {
  const a = createAvatar();
  const cape = a.parts.body.children.find((c) => c.isGroup && c.position.z < 0);
  a.setCape({ width: 64, height: 32, data: new Uint8ClampedArray(64 * 32 * 4) });
  assert.ok(cape.visible);
  a.setCape(null);
  assert.ok(!cape.visible);
  assert.throws(() => a.setCape({ width: 32, height: 32, data: new Uint8ClampedArray(32 * 32 * 4) }));
});
