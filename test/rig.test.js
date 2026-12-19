import test from 'node:test';
import assert from 'node:assert/strict';
import { neutralRig, mixRig } from '../src/rig.js';

test('mixRig lerps numbers and keeps keys missing from a partial rig', () => {
  const r = mixRig(neutralRig(), { head: { yaw: 1 }, mouth: 1 }, 0.5);
  assert.equal(r.head.yaw, 0.5);
  assert.equal(r.head.pitch, 0);
  assert.equal(r.mouth, 0.5);
  assert.deepEqual(r.armL, { x: 0, z: 0 });
});
