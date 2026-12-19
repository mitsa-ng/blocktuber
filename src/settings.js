import { defaultFaceConfig } from './faces.js';

const KEY = 'blocktuber.settings';

export const DEFAULTS = {
  mirror: true, trackPose: true, smoothing: 0.08, headGain: 1, mouthSource: 'face', micGain: 1,
  background: { mode: 'chroma', color: '#00ff00' }, nametag: { text: '', visible: false },
  camera: { distance: 90, height: 18, fov: 30 }, faces: null, slim: null,
};

const isObj = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);
const bool = (v, d) => (typeof v === 'boolean' ? v : d);
const num = (v, d, lo, hi) => (typeof v === 'number' && Number.isFinite(v) ? Math.min(hi, Math.max(lo, v)) : d);
const oneOf = (v, list, d) => (list.includes(v) ? v : d);
const hex = (v, d) => (typeof v === 'string' && /^#[0-9a-fA-F]{6}$/.test(v) ? v : d);
const idxList = (v, d) =>
  Array.isArray(v) && v.length <= 64 && v.every((n) => Number.isInteger(n) && n >= 0 && n < 64) ? [...v] : d;
const rgb = (v, d) =>
  Array.isArray(v) && v.length === 3 && v.every((n) => Number.isInteger(n) && n >= 0 && n <= 255) ? [...v] : d;

function mergeFaces(f) {
  if (!isObj(f)) return null;
  const d = defaultFaceConfig();
  return {
    eyeL: idxList(f.eyeL, d.eyeL), eyeR: idxList(f.eyeR, d.eyeR), mouth: idxList(f.mouth, d.mouth),
    lidColor: f.lidColor === null ? null : rgb(f.lidColor, null),
    mouthColor: rgb(f.mouthColor, d.mouthColor),
  };
}

export function mergeSettings(loaded) {
  const l = isObj(loaded) ? loaded : {};
  const D = DEFAULTS;
  const bg = isObj(l.background) ? l.background : {};
  const nt = isObj(l.nametag) ? l.nametag : {};
  const cam = isObj(l.camera) ? l.camera : {};
  return {
    mirror: bool(l.mirror, D.mirror),
    trackPose: bool(l.trackPose, D.trackPose),
    smoothing: num(l.smoothing, D.smoothing, 0, 1),
    headGain: num(l.headGain, D.headGain, 0, 3),
    mouthSource: oneOf(l.mouthSource, ['face', 'mic', 'both'], D.mouthSource),
    micGain: num(l.micGain, D.micGain, 0, 10),
    background: {
      mode: oneOf(bg.mode, ['chroma', 'color', 'image'], D.background.mode),
      color: hex(bg.color, D.background.color),
    },
    nametag: {
      text: typeof nt.text === 'string' ? nt.text.slice(0, 64) : D.nametag.text,
      visible: bool(nt.visible, D.nametag.visible),
    },
    camera: {
      distance: num(cam.distance, D.camera.distance, 10, 300),
      height: num(cam.height, D.camera.height, -50, 100),
      fov: num(cam.fov, D.camera.fov, 10, 90),
    },
    faces: mergeFaces(l.faces),
    slim: l.slim === true || l.slim === false ? l.slim : null,
  };
}

export function loadSettings(storage) {
  try { return mergeSettings(JSON.parse(storage.getItem(KEY))); } catch { return mergeSettings(null); }
}

export function saveSettings(settings, storage) {
  try { storage.setItem(KEY, JSON.stringify(mergeSettings(settings))); } catch { /* quota/denied: settings just don't persist */ }
}

export const exportSettings = (settings) => JSON.stringify(mergeSettings(settings), null, 2);

export const importSettings = (text) => mergeSettings(JSON.parse(text));
