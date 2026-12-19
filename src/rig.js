/**
 * RigState: every angle is the three.js local rotation (radians) of that part's pivot.
 * Avatar faces +Z; armL/legL are the avatar's own left (world +X, screen right).
 * @typedef {{
 *   head: {yaw:number, pitch:number, roll:number},
 *   body: {yaw:number, roll:number},
 *   armL: {x:number, z:number}, armR: {x:number, z:number},
 *   legL: {x:number}, legR: {x:number},
 *   blinkL:number, blinkR:number, mouth:number
 * }} RigState
 */

/** @returns {RigState} */
export function neutralRig() {
  return {
    head: { yaw: 0, pitch: 0, roll: 0 },
    body: { yaw: 0, roll: 0 },
    armL: { x: 0, z: 0 }, armR: { x: 0, z: 0 },
    legL: { x: 0 }, legR: { x: 0 },
    blinkL: 0, blinkR: 0, mouth: 0,
  };
}

/** Deep lerp from a to b; keys missing in b keep a's value, so b may be a partial rig. */
export function mixRig(a, b, t) {
  const out = {};
  for (const k in a) {
    const av = a[k], bv = b?.[k];
    out[k] = typeof av === 'object' ? mixRig(av, bv, t)
      : typeof bv === 'number' ? av + (bv - av) * t : av;
  }
  return out;
}
