import test from 'node:test';
import assert from 'node:assert/strict';
import { solveFace, solvePose, createCalibration, createRigSmoother } from '../src/solver.js';
import { neutralRig } from '../src/rig.js';

// column-major 4x4 from a row-major 3x3
const mat = (r) => ({ data: [r[0][0], r[1][0], r[2][0], 0, r[0][1], r[1][1], r[2][1], 0, r[0][2], r[1][2], r[2][2], 0, 0, 0, 0, 1] });
const Ry = (t) => [[Math.cos(t), 0, Math.sin(t)], [0, 1, 0], [-Math.sin(t), 0, Math.cos(t)]];
const Rx = (t) => [[1, 0, 0], [0, Math.cos(t), -Math.sin(t)], [0, Math.sin(t), Math.cos(t)]];
const Rz = (t) => [[Math.cos(t), -Math.sin(t), 0], [Math.sin(t), Math.cos(t), 0], [0, 0, 1]];
const mul = (a, b) => a.map((row) => [0, 1, 2].map((j) => row[0] * b[0][j] + row[1] * b[1][j] + row[2] * b[2][j]));
const face = (r, blend = {}) => ({
  facialTransformationMatrixes: [mat(r)],
  faceBlendshapes: [{ categories: Object.entries(blend).map(([categoryName, score]) => ({ categoryName, score })) }],
});
const I = Rx(0);
const near = (a, b, m) => assert.ok(Math.abs(a - b) < 1e-9, `${m}: ${a} vs ${b}`);

test('missing face -> null', () => {
  assert.equal(solveFace({ facialTransformationMatrixes: [] }), null);
  assert.equal(solveFace(null), null);
});

test('identity matrix -> zero angles in both mirror modes', () => {
  for (const mirror of [true, false]) {
    const f = solveFace(face(I), { mirror });
    near(f.head.yaw, 0, 'yaw'); near(f.head.pitch, 0, 'pitch'); near(f.head.roll, 0, 'roll');
  }
});

test('user turns to their right (nose toward image -X): mirror yaw>0 (screen right), non-mirror yaw<0', () => {
  const r = Ry(-0.4);
  near(solveFace(face(r), { mirror: true }).head.yaw, 0.4, 'mirror');
  near(solveFace(face(r), { mirror: false }).head.yaw, -0.4, 'plain');
});

test('looking down (nose toward -Y) -> pitch>0 in both modes', () => {
  for (const mirror of [true, false]) near(solveFace(face(Rx(0.3)), { mirror }).head.pitch, 0.3, 'pitch');
});

test('head top toward image -X: plain roll>0 (top to screen left), mirror roll<0', () => {
  near(solveFace(face(Rz(0.25)), { mirror: false }).head.roll, 0.25, 'plain');
  near(solveFace(face(Rz(0.25)), { mirror: true }).head.roll, -0.25, 'mirror');
});

test('combined yaw/pitch/roll round-trips (plain) and mirrors yaw/roll', () => {
  const r = mul(Ry(0.5), mul(Rx(-0.2), Rz(0.3)));
  const p = solveFace(face(r), { mirror: false }).head, m = solveFace(face(r), { mirror: true }).head;
  near(p.yaw, 0.5, 'yaw'); near(p.pitch, -0.2, 'pitch'); near(p.roll, 0.3, 'roll');
  near(m.yaw, -0.5, 'm yaw'); near(m.pitch, -0.2, 'm pitch'); near(m.roll, -0.3, 'm roll');
});

test('mirror swaps blink: user right eye drives blinkL; plain keeps sides; jawOpen -> mouth', () => {
  const f = face(I, { eyeBlinkLeft: 0.2, eyeBlinkRight: 0.9, jawOpen: 0.5 });
  const m = solveFace(f, { mirror: true }), p = solveFace(f, { mirror: false });
  assert.deepEqual([m.blinkL, m.blinkR, m.mouth], [0.9, 0.2, 0.5]);
  assert.deepEqual([p.blinkL, p.blinkR], [0.2, 0.9]);
});

// 33 landmarks; set shoulder/elbow for the person's left (11,13) and right (12,14)
function pose({ left, right }, vis = 1) {
  const lm = Array.from({ length: 33 }, () => ({ x: 0, y: 0, z: 0, visibility: vis }));
  // person's left is at image +X
  lm[11] = { x: 0.2, y: 0, z: 0, visibility: vis }; lm[12] = { x: -0.2, y: 0, z: 0, visibility: vis };
  lm[13] = { ...lm[11], x: 0.2 + left[0], y: left[1], z: left[2] };
  lm[14] = { ...lm[12], x: -0.2 + right[0], y: right[1], z: right[2] };
  return { worldLandmarks: [lm] };
}
const down = [0, 0.3, 0];

test('arms hanging straight down -> x~0,z~0 both modes', () => {
  for (const mirror of [true, false]) {
    const s = solvePose(pose({ left: down, right: down }), { mirror });
    for (const a of [s.armL, s.armR]) { near(a.x, 0, 'x'); near(a.z, 0, 'z'); }
  }
});

test('plain: person left arm to image +X -> armL z>0; person right arm to image -X -> armR z<0', () => {
  const s = solvePose(pose({ left: [0.3, 0.3, 0], right: [-0.3, 0.3, 0] }), { mirror: false });
  near(s.armL.z, Math.PI / 4, 'armL'); near(s.armR.z, -Math.PI / 4, 'armR');
});

test('mirror: person right arm raised to image -X drives armL with z>0; left arm drives armR z<0', () => {
  const s = solvePose(pose({ left: [0.3, 0.3, 0], right: [-0.3, 0.3, 0] }), { mirror: true });
  near(s.armL.z, Math.PI / 4, 'armL'); near(s.armR.z, -Math.PI / 4, 'armR');
});

test('forward arm (elbow toward camera, -Z) -> x<0 for both arms', () => {
  const s = solvePose(pose({ left: [0, 0.3, -0.3], right: [0, 0.3, -0.3] }));
  near(s.armL.x, -Math.PI / 4, 'armL'); near(s.armR.x, -Math.PI / 4, 'armR');
});

test('mirror: only person right arm raised -> only armL moves', () => {
  const s = solvePose(pose({ left: down, right: [-0.3, 0, 0] }), { mirror: true });
  near(s.armL.z, Math.PI / 2, 'armL'); near(s.armR.z, 0, 'armR');
});

test('low visibility -> null arm; no landmarks -> null', () => {
  const p = pose({ left: down, right: down });
  p.worldLandmarks[0][13].visibility = 0.3;
  const s = solvePose(p, { mirror: false });
  assert.equal(s.armL, null);
  assert.notEqual(s.armR, null);
  assert.equal(solvePose({ worldLandmarks: [] }), null);
});

test('calibration subtracts neutral head angles', () => {
  const c = createCalibration();
  const f = (y) => ({ head: { yaw: y, pitch: 0.1, roll: 0 }, blinkL: 0, blinkR: 0, mouth: 0 });
  assert.equal(c.apply(f(0.5)).head.yaw, 0.5);
  c.set(f(0.2));
  near(c.apply(f(0.5)).head.yaw, 0.3, 'yaw'); near(c.apply(f(0.5)).head.pitch, 0, 'pitch');
  assert.equal(c.apply(null), null);
});

test('smoother converges, halves the gap per half-life, and is frame-rate independent', () => {
  const target = () => ({ ...neutralRig(), head: { yaw: 1, pitch: 0, roll: 0 } });
  const run = (dts) => { const s = createRigSmoother(0.1); s(neutralRig(), 0); let o; for (const dt of dts) o = s(target(), dt); return o.head.yaw; };
  near(run([0.1]), 0.5, 'half-life');
  near(run([1 / 60, 1 / 60]), run([1 / 30]), 'dt independence');
  assert.ok(run(Array(100).fill(0.1)) > 0.999);
});
