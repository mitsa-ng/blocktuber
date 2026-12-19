import * as THREE from 'three';
import { defaultSkin } from './skin.js';

const OUT = 0.25; // per-side inflation of the outer layer

// Box with per-face UVs for the standard skin layout. Texture rows: DataTexture is unflipped, so v = row / height.
function boxGeo(w, h, d, [u, v], grow, texH) {
  const [W, H, D] = [w + 2 * grow, h + 2 * grow, d + 2 * grow];
  const g = new THREE.BoxGeometry(W, H, D);
  const { position: p, normal: n, uv } = g.attributes;
  for (let i = 0; i < p.count; i++) {
    const sx = p.getX(i) / W + 0.5, sy = p.getY(i) / H + 0.5, sz = p.getZ(i) / D + 0.5;
    let X, Y;
    if (n.getZ(i) > 0.5) { X = u + d + sx * w; Y = v + d + (1 - sy) * h; } // front (+Z)
    else if (n.getZ(i) < -0.5) { X = u + 2 * d + w + (1 - sx) * w; Y = v + d + (1 - sy) * h; } // back
    else if (n.getX(i) < -0.5) { X = u + sz * d; Y = v + d + (1 - sy) * h; } // avatar's right side (-X)
    else if (n.getX(i) > 0.5) { X = u + d + w + (1 - sz) * d; Y = v + d + (1 - sy) * h; } // avatar's left side (+X)
    else if (n.getY(i) > 0.5) { X = u + d + sx * w; Y = v + sz * d; } // top: front edge at the bottom
    else { X = u + d + w + sx * w; Y = v + (1 - sz) * d; } // bottom: front edge at the top
    uv.setXY(i, X / 64, Y / texH);
  }
  return g;
}

function makeTexture(w, h) {
  const t = new THREE.DataTexture(new Uint8Array(w * h * 4), w, h);
  t.magFilter = t.minFilter = THREE.NearestFilter;
  t.generateMipmaps = false;
  t.colorSpace = THREE.SRGBColorSpace;
  t.needsUpdate = true;
  return t;
}

export function createAvatar() {
  const tex = makeTexture(64, 64), capeTex = makeTexture(64, 32);
  const baseMat = new THREE.MeshBasicMaterial({ map: tex });
  const outerMat = new THREE.MeshBasicMaterial({ map: tex, transparent: true, alphaTest: 0.5, side: THREE.DoubleSide });
  const capeMat = new THREE.MeshBasicMaterial({ map: capeTex, transparent: true, alphaTest: 0.5 });

  const root = new THREE.Group();
  const parts = Object.fromEntries(['head', 'body', 'armL', 'armR', 'legL', 'legR'].map((k) => [k, new THREE.Group()]));
  const at = (g, x, y) => { g.position.set(x, y, 0); return g; };
  // body pivots at the hips and carries head, arms and cape; legs stay on the root.
  at(parts.body, 0, 12).add(at(parts.head, 0, 12), at(parts.armL, 6, 10), at(parts.armR, -6, 10));
  root.add(parts.body, at(parts.legL, 2, 12), at(parts.legR, -2, 12));

  // Each part: base mesh + inflated outer mesh; meshes[i] = [base, outer], reshaped when arm width changes.
  const spec = {
    head: [[8, 8, 8], [0, 0], [32, 0], 4],
    body: [[8, 12, 4], [16, 16], [16, 32], 6],
    armL: [[4, 12, 4], [32, 48], [48, 48], -4],
    armR: [[4, 12, 4], [40, 16], [40, 32], -4],
    legL: [[4, 12, 4], [16, 48], [0, 48], -6],
    legR: [[4, 12, 4], [0, 16], [0, 32], -6],
  };
  const meshes = {};
  const shape = (k, size = spec[k][0]) => meshes[k].forEach((m, i) => {
    m.geometry.dispose();
    m.geometry = boxGeo(...size, spec[k][1 + i], i * OUT, 64);
  });
  for (const k in spec) {
    meshes[k] = [baseMat, outerMat].map((mat, i) => {
      const m = new THREE.Mesh(undefined, mat);
      m.position.y = spec[k][3];
      m.userData.layer = i ? 'outer' : 'base';
      parts[k].add(m);
      return m;
    });
    shape(k);
  }

  const cape = new THREE.Group();
  const capeMesh = new THREE.Mesh(boxGeo(10, 16, 1, [0, 0], 0, 32), capeMat);
  capeMesh.position.set(0, -8, 0.5);
  cape.add(capeMesh);
  cape.position.set(0, 12, -2.25);
  cape.rotation.y = Math.PI; // texture "front" faces away from the body
  cape.visible = false;
  parts.body.add(cape);

  const skinData = new Uint8ClampedArray(64 * 64 * 4);
  const patch = new Uint8ClampedArray(256);
  let patched = false, slim = null;

  function paint() {
    const px = tex.image.data;
    px.set(skinData);
    if (patched) {
      for (let i = 0; i < 64; i++) {
        if (patch[i * 4 + 3] === 0) continue;
        const o = ((8 + (i >> 3)) * 64 + 8 + (i & 7)) * 4;
        for (let c = 0; c < 4; c++) px[o + c] = patch[i * 4 + c];
      }
    }
    tex.needsUpdate = true;
  }

  function setSkin(skin) {
    if (!skin?.data || skin.data.length !== skinData.length) throw new Error('setSkin expects 64x64 RGBA skin data');
    skinData.set(skin.data);
    paint();
    if (!!skin.slim === slim) return;
    slim = !!skin.slim;
    const size = [slim ? 3 : 4, 12, 4];
    shape('armL', size); shape('armR', size);
    parts.armL.position.x = slim ? 5.5 : 6;
    parts.armR.position.x = slim ? -5.5 : -6;
  }

  function setCape(c) {
    if (c) {
      if (c.width !== 64 || c.height !== 32 || c.data.length !== 64 * 32 * 4) throw new Error('setCape expects 64x32 RGBA data');
      capeTex.image.data.set(c.data);
      capeTex.needsUpdate = true;
    }
    cape.visible = !!c;
  }

  function setFacePatch(p) {
    if (!p) {
      if (!patched) return;
      patched = false;
    } else {
      if (patched && patch.every((v, i) => v === p[i])) return;
      patch.set(p);
      patched = true;
    }
    paint();
  }

  function applyRig(r) {
    parts.head.rotation.set(r.head.pitch, r.head.yaw, r.head.roll);
    parts.body.rotation.set(0, r.body.yaw, r.body.roll);
    parts.armL.rotation.set(r.armL.x, 0, r.armL.z);
    parts.armR.rotation.set(r.armR.x, 0, r.armR.z);
    parts.legL.rotation.x = r.legL.x;
    parts.legR.rotation.x = r.legR.x;
  }

  parts.head.rotation.order = 'YXZ'; // matches the solver's yaw-pitch-roll decomposition
  setSkin(defaultSkin());
  return { root, parts, setSkin, setCape, setFacePatch, applyRig };
}
