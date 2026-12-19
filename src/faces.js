export function defaultFaceConfig() {
  return { eyeL: [37, 38], eyeR: [33, 34], mouth: [51, 52], lidColor: null, mouthColor: [90, 40, 40] };
}

// skinData: the 64x64 RGBA array (or a {data} skin). Head-front region is skin x 8..15, y 8..15.
export function buildFacePatch(skinData, config, { blinkL, blinkR, mouth }) {
  if (!blinkL && !blinkR && !mouth) return null;
  const d = skinData.data ?? skinData;
  const out = new Uint8ClampedArray(256);
  const put = (i, r, g, b) => { out.set([r, g, b, 255], i * 4); };
  const lid = (i) => {
    if (config.lidColor) return put(i, ...config.lidColor);
    const y = i >> 3, x = i & 7;
    const s = ((8 + Math.max(y - 1, 0)) * 64 + 8 + x) * 4;
    put(i, d[s], d[s + 1], d[s + 2]);
  };
  if (blinkL) config.eyeL.forEach(lid);
  if (blinkR) config.eyeR.forEach(lid);
  if (mouth) config.mouth.forEach((i) => put(i, ...config.mouthColor));
  return out;
}

export function createExpression() {
  const s = { blinkL: false, blinkR: false, mouth: false };
  const upd = (on, v) => (on ? v >= 0.4 : v > 0.6);
  return (rig) => {
    for (const k in s) s[k] = upd(s[k], rig[k]);
    return { ...s };
  };
}
