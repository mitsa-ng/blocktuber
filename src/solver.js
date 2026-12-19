import { mixRig } from './rig.js';

const score = (res, name) => res.faceBlendshapes?.[0]?.categories?.find((c) => c.categoryName === name)?.score ?? 0;

// Matrix is column-major, R[r][c] = d[c*4+r]; head is decomposed as R = Ry(yaw) Rx(pitch) Rz(roll) (three 'YXZ').
// Mirror reflects x (M R M, M = diag(-1,1,1)), which flips the sign of R01, R02, R10, R20.
export function solveFace(result, { mirror = true } = {}) {
  const d = result?.facialTransformationMatrixes?.[0]?.data;
  if (!d) return null;
  const s = mirror ? -1 : 1;
  const r02 = d[8], r10 = d[1], r12 = d[9], r11 = d[5], r22 = d[10];
  const blink = (n) => Math.min(1, Math.max(0, score(result, n)));
  return {
    head: {
      yaw: Math.atan2(s * r02, r22),
      pitch: Math.atan2(-r12, Math.hypot(r02, r22)),
      roll: Math.atan2(s * r10, r11),
    },
    blinkL: blink(mirror ? 'eyeBlinkRight' : 'eyeBlinkLeft'),
    blinkR: blink(mirror ? 'eyeBlinkLeft' : 'eyeBlinkRight'),
    mouth: blink('jawOpen'),
  };
}

// Pose world: +X image right, +Y down, -Z toward camera. Avatar frame: +X right, +Y up, +Z toward camera (mirror flips X).
// Pivot rotation is Rx(x)*Rz(z) applied to (0,-1,0): v = (sin z, -cos z cos x, -cos z sin x).
// shortcut: arm raised above horizontal (|z| > 90deg) is not representable, upgrade with a full Euler solve if needed.
function solveArm(lm, shoulder, elbow, mirror) {
  const a = lm[shoulder], b = lm[elbow];
  if (!a || !b || !(a.visibility >= 0.5) || !(b.visibility >= 0.5)) return null;
  const vx = (mirror ? -1 : 1) * (b.x - a.x), vy = -(b.y - a.y), vz = -(b.z - a.z);
  const len = Math.hypot(vx, vy, vz);
  if (!len) return null;
  return { x: Math.atan2(-vz, -vy), z: Math.atan2(vx, Math.hypot(vy, vz)) };
}

export function solvePose(result, { mirror = true } = {}) {
  const lm = result?.worldLandmarks?.[0];
  if (!lm) return null;
  // landmark 11/13 = person's left; in mirror mode the person's right arm drives armL.
  const left = mirror ? [12, 14] : [11, 13], right = mirror ? [11, 13] : [12, 14];
  return { armL: solveArm(lm, ...left, mirror), armR: solveArm(lm, ...right, mirror) };
}

export function createCalibration() {
  let neutral = { yaw: 0, pitch: 0, roll: 0 };
  return {
    set(face) { if (face) neutral = { ...face.head }; },
    apply(face) {
      if (!face) return face;
      const h = face.head;
      return { ...face, head: { yaw: h.yaw - neutral.yaw, pitch: h.pitch - neutral.pitch, roll: h.roll - neutral.roll } };
    },
  };
}

export function createRigSmoother(halfLifeSeconds) {
  let prev = null;
  return (rig, dt) => {
    const a = halfLifeSeconds > 0 ? 1 - Math.pow(0.5, dt / halfLifeSeconds) : 1;
    return (prev = prev ? mixRig(prev, rig, a) : rig);
  };
}
