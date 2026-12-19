const W = 64;

/** Copy a w*h block from (sx,sy) to (dx,dy), mirrored horizontally. */
function copyFlipped(d, sx, sy, w, h, dx, dy) {
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const s = ((sy + y) * W + sx + x) * 4, t = ((dy + y) * W + dx + w - 1 - x) * 4;
      d.copyWithin(t, s, s + 4);
    }
  }
}

/** Legacy 64x32 limb (4x12x4 at u,v) -> mirrored copy at (du,dv); left/right side faces swap places. */
function mirrorLimb(d, u, v, du, dv) {
  const dx = du - u, dy = dv - v;
  for (const [x, w, h, y] of [[4, 4, 4, 0], [8, 4, 4, 0], [4, 4, 12, 4], [12, 4, 12, 4]]) copyFlipped(d, u + x, v + y, w, h, u + x + dx, v + y + dy);
  copyFlipped(d, u, v + 4, 4, 12, u + 8 + dx, v + 4 + dy);
  copyFlipped(d, u + 8, v + 4, 4, 12, u + dx, v + 4 + dy);
}

export function normalizeSkin({ width, height, data }) {
  if (width !== 64 || (height !== 64 && height !== 32)) throw new Error(`Skin must be 64x64 (or legacy 64x32), got ${width}x${height}`);
  if (!data || data.length !== width * height * 4) throw new Error('Skin pixel data does not match its width/height');
  const out = new Uint8ClampedArray(W * W * 4);
  out.set(data);
  if (height === 32) {
    mirrorLimb(out, 0, 16, 16, 48);
    mirrorLimb(out, 40, 16, 32, 48);
    return { data: out, slim: false };
  }
  return { data: out, slim: out[(20 * W + 54) * 4 + 3] === 0 };
}

const hex = (c) => [(c >> 16) & 255, (c >> 8) & 255, c & 255];

/** Original placeholder character: flat colours, hair, face (eyes row 4, mouth row 6), shirt, trousers. */
export function defaultSkin() {
  const data = new Uint8ClampedArray(W * W * 4);
  const fill = (x, y, w, h, c) => {
    const [r, g, b] = hex(c);
    for (let j = y; j < y + h; j++) for (let i = x; i < x + w; i++) data.set([r, g, b, 255], (j * W + i) * 4);
  };
  const SKIN = 0xe8b894, HAIR = 0x5a3a2a, SHIRT = 0x2a9d8f, PANTS = 0x264653, SHOE = 0x1d1d26;
  fill(0, 0, 32, 16, SKIN); // head
  fill(8, 0, 8, 8, HAIR); fill(24, 8, 8, 8, HAIR); // top, back
  fill(0, 8, 8, 3, HAIR); fill(16, 8, 8, 3, HAIR); fill(8, 8, 8, 2, HAIR); // sides, fringe
  fill(9, 12, 2, 1, 0x20304a); fill(13, 12, 2, 1, 0x20304a); // eyes (face row 4)
  fill(11, 14, 2, 1, 0xb5453f); // mouth (face row 6)
  fill(16, 16, 24, 16, SHIRT); // body
  for (const [u, v] of [[40, 16], [32, 48]]) { fill(u, v, 16, 16, SKIN); fill(u, v, 16, 9, SHIRT); } // arms with sleeves
  for (const [u, v] of [[0, 16], [16, 48]]) { fill(u, v, 16, 16, PANTS); fill(u, v + 14, 16, 2, SHOE); } // legs with shoes
  return { data, slim: false };
}

export async function loadSkinFile(blob) {
  const bmp = await createImageBitmap(blob);
  try {
    const ctx = new OffscreenCanvas(bmp.width, bmp.height).getContext('2d', { willReadFrequently: true });
    ctx.drawImage(bmp, 0, 0);
    return normalizeSkin(ctx.getImageData(0, 0, bmp.width, bmp.height));
  } finally { bmp.close(); }
}
