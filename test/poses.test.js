import { test } from 'node:test';
import assert from 'node:assert/strict';
import { POSES, createPoser } from '../src/poses.js';
import { neutralRig } from '../src/rig.js';

const nums = (o) => Object.values(o).flatMap((v) => (typeof v === 'object' ? nums(v) : [v]));

test('poses are partial rigs with finite numbers', () => {
  for (const [name, f] of Object.entries(POSES)) {
    const p = f(0.37);
    assert.ok(Object.keys(p).length < Object.keys(neutralRig()).length, name);
    assert.ok(nums(p).every(Number.isFinite), name);
  }
  assert.equal(POSES.wave(1).head, undefined);
});

test('sign conventions', () => {
  assert.ok(POSES.wave(0.2).armL.z > 0);
  assert.ok(POSES.tpose().armL.z > 1 && POSES.tpose().armR.z < -1);
  assert.ok(POSES.sit().legL.x < 0 && POSES.sit().legR.x < 0);
  assert.ok(POSES.cheer(0).armL.z > 0 && POSES.cheer(0).armR.z < 0);
});

test('poser eases in, out, and never mutates input', () => {
  const p = createPoser();
  const rig = neutralRig();
  const snap = JSON.stringify(rig);
  p.trigger('tpose');
  assert.equal(p.active, 'tpose');
  const mid = p.apply(rig, 0.1, 1);
  assert.ok(mid.armL.z > 0.5 && mid.armL.z < Math.PI / 2 - 0.1);
  const full = p.apply(rig, 0.2, 1);
  assert.ok(Math.abs(full.armL.z - Math.PI / 2 - 0.03) < 0.06);
  assert.equal(JSON.stringify(rig), snap);
  p.trigger(null);
  assert.equal(p.active, null);
  const end = p.apply(rig, 0.5, 2);
  assert.ok(Math.abs(end.armL.z) < 0.06 && Math.abs(end.armR.z) < 0.06);
  assert.deepEqual(end.head, rig.head);
  assert.equal(end.legL.x, 0);
});
