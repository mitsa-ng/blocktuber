import { mixRig } from './rig.js';

const PI = Math.PI;
const EASE = 0.2;

// Each pose returns only the parts it controls; the rest stays with tracking.
export const POSES = {
  wave: (t) => ({ armL: { x: 0, z: 2.5 + 0.35 * Math.sin(t * 10) } }),
  tpose: () => ({ armL: { x: 0, z: PI / 2 }, armR: { x: 0, z: -PI / 2 } }),
  sit: () => ({ legL: { x: -PI / 2 }, legR: { x: -PI / 2 }, armL: { x: -0.35, z: 0.1 }, armR: { x: -0.35, z: -0.1 } }),
  cheer: (t) => {
    const b = 0.2 * Math.sin(t * 8);
    return { armL: { x: 0, z: 2.8 + b }, armR: { x: 0, z: -2.8 - b } };
  },
  shrug: (t) => {
    const s = 0.08 * Math.sin(t * 3);
    return { armL: { x: -0.3, z: 0.7 + s }, armR: { x: -0.3, z: -0.7 - s }, head: { roll: 0.12 } };
  },
  armsCrossed: () => ({ armL: { x: -1.2, z: -0.55 }, armR: { x: -1.2, z: 0.55 } }),
};

export function createPoser() {
  let name = null; // pose being shown or easing out
  let want = false;
  let w = 0;
  return {
    trigger(n) {
      if (n && POSES[n]) { name = n; want = true; } else want = false;
    },
    get active() { return want ? name : null; },
    apply(rig, dt, t) {
      w = Math.min(1, Math.max(0, w + (want ? dt : -dt) / EASE));
      const out = mixRig(rig, w > 0 ? POSES[name](t) : null, w);
      const sway = 0.02 * Math.sin(t * 1.6);
      out.armL.z += 0.03 + sway;
      out.armR.z -= 0.03 + sway;
      return out;
    },
  };
}
