import { createStage } from './stage.js';
import { neutralRig } from './rig.js';
import { createRelay } from './relay.js';
import { playerSkin, SKIN_ERRORS } from './playerskin.js';

const native = !!globalThis.Capacitor?.isNativePlatform?.();
import { DEFAULTS, mergeSettings, loadSettings, saveSettings, exportSettings, importSettings } from './settings.js';
import { defaultSkin, normalizeSkin } from './skin.js';
import { solveFace, solvePose, createCalibration, createRigSmoother } from './solver.js';
import { POSES, createPoser } from './poses.js';
import { createBackground } from './background.js';
import { createMic } from './audio.js';
import { createRecorder } from './recorder.js';

const overlayMode = new URLSearchParams(location.search).has('overlay');
const stage = createStage(document.getElementById('stage'));
const state = { rig: neutralRig(), tracking: false };
let settings = mergeSettings(null);
globalThis.blocktuber = {
  get rig() { return state.rig; },
  get tracking() { return state.tracking; },
  get settings() { return settings; },
  stage,
};

const SKIN_BYTES = 64 * 64 * 4, CAPE_BYTES = 64 * 32 * 4;
const b64len = (n) => Math.ceil(n / 3) * 4;

function toB64(bytes) {
  let s = '';
  for (let i = 0; i < bytes.length; i += 0x8000) s += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return btoa(s);
}

function fromB64(s, bytes) {
  if (typeof s !== 'string' || s.length !== b64len(bytes)) return null;
  try {
    const bin = atob(s);
    if (bin.length !== bytes) return null;
    return Uint8ClampedArray.from(bin, (c) => c.charCodeAt(0));
  } catch { return null; }
}

// Rebuilds a rig from untrusted input: only the known shape, finite numbers, bounded.
function cleanRig(r, tpl = neutralRig()) {
  if (!r || typeof r !== 'object') return null;
  const out = {};
  for (const k in tpl) {
    if (typeof tpl[k] === 'object') {
      out[k] = cleanRig(r[k], tpl[k]);
      if (!out[k]) return null;
    } else out[k] = typeof r[k] === 'number' && Number.isFinite(r[k]) ? Math.max(-10, Math.min(10, r[k])) : 0;
  }
  return out;
}

function runLoop(step) {
  let last = performance.now();
  const tick = (now) => {
    requestAnimationFrame(tick);
    const dt = Math.max(0, Math.min(0.1, (now - last) / 1000)); // first rAF timestamp can precede `last`
    last = now;
    step(dt, now / 1000);
    stage.render();
  };
  requestAnimationFrame(tick);
}

function startOverlay() {
  document.getElementById('boot')?.remove();
  stage.setCamera(settings.camera);
  const smooth = createRigSmoother(0.03); // relay sends ~30 rigs/s, the screen draws more
  let target = neutralRig();
  const handlers = {
    skin(m) {
      const data = fromB64(m.data, SKIN_BYTES);
      if (data) stage.setSkin({ data, slim: m.slim === true });
    },
    cape(m) {
      if (m.data === null) return stage.setCape(null);
      const data = fromB64(m.data, CAPE_BYTES);
      if (data) stage.setCape({ width: 64, height: 32, data });
    },
    look(m) {
      const s = mergeSettings({ faces: m.faces, nametag: m.nametag, camera: m.camera });
      settings = { ...settings, faces: s.faces, nametag: s.nametag, camera: s.camera };
      stage.setFaces(s.faces);
      stage.setNametag(s.nametag);
      stage.setCamera(s.camera);
    },
    rig(m) { target = cleanRig(m.rig) ?? target; },
  };
  createRelay({
    onMessage(m) {
      if (m && typeof m === 'object' && Object.hasOwn(handlers, m.type)) handlers[m.type](m);
    },
  });
  runLoop((dt) => {
    state.rig = smooth(target, dt);
    stage.showRig(state.rig);
  });
}

const download = (blob, name) => {
  const a = Object.assign(document.createElement('a'), { href: URL.createObjectURL(blob), download: name });
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 10000);
};

async function readImage(file) {
  const bmp = await createImageBitmap(file);
  try {
    const ctx = new OffscreenCanvas(bmp.width, bmp.height).getContext('2d', { willReadFrequently: true });
    ctx.drawImage(bmp, 0, 0);
    return ctx.getImageData(0, 0, bmp.width, bmp.height);
  } finally { bmp.close(); }
}

const MIME = { png: 'image/png', jpg: 'image/jpeg', jpeg: 'image/jpeg', gif: 'image/gif', webp: 'image/webp', mp4: 'video/mp4', webm: 'video/webm', json: 'application/json' };
const fileType = (f) => f.type || MIME[f.name.split('.').pop().toLowerCase()] || '';

function explain(e, what) {
  const m = e?.message || String(e);
  const wasmOrModel = /\.task|model|fetch|404|network/i.test(m);
  if (e?.name === 'NotAllowedError' || e?.name === 'SecurityError') return { text: `The ${what} is blocked. Allow ${what} access for this app in your system privacy settings, then try again.`, detail: m };
  if (e?.name === 'NotFoundError' || e?.name === 'OverconstrainedError') return { text: `No ${what} was found. Connect one and try again.`, detail: m };
  if (e?.name === 'NotReadableError') return { text: `The ${what} could not be opened. Another app may be using it. Close that app and try again.`, detail: m };
  if (what === 'camera' && wasmOrModel) return { text: 'The tracking models are missing or could not be loaded. Run "npm run models" in the app folder, then try again.', detail: m };
  return { text: `Something went wrong: ${m}`, detail: '' };
}

async function startStudio() {
  const { createUI } = await import('./ui.js'); // overlay never loads the control panel
  settings = loadSettings(localStorage);
  const save = () => saveSettings(settings, localStorage);
  const background = createBackground(stage.scene);
  const poser = createPoser();
  const calibration = createCalibration();
  const mic = createMic();
  const recorder = createRecorder(document.getElementById('stage'), () => mic.stream);
  let smooth = createRigSmoother(settings.smoothing);

  let skin = defaultSkin(), cape = null;
  let tracker = null, status = 'idle', startId = 0, startedWithPose = true;
  let rawFace = null, arms = null, micOn = false, micLevel = 0, lastSent = 0;

  // The relay is created before the UI so sticky messages can go out the moment the socket opens.
  const relay = native ? { send() {} } // the mobile app has no local server to relay through
    : createRelay({ onMessage() {}, onOpen: () => { sendSkin(); sendCape(); sendLook(); } });
  const sendSkin = () => relay.send({ type: 'skin', sticky: true, data: toB64(stage.skin.data), slim: stage.skin.slim });
  const sendCape = () => relay.send({ type: 'cape', sticky: true, data: cape ? toB64(cape.data) : null });
  const sendLook = () => relay.send({ type: 'look', sticky: true, faces: settings.faces, nametag: settings.nametag, camera: settings.camera });

  const ui = createUI({ settings, stage, poseNames: Object.keys(POSES), actions: {
    changed, toggleWebcam, calibrate, handleFile, pickSkin: (f) => run(() => setSkin(f)),
    playerSkin: (name) => run(async () => {
      if (!/^[A-Za-z0-9_]{1,16}$/.test(name)) throw new Error('Player names are 1 to 16 letters, digits or underscores.');
      ui.say(`Loading the skin of ${name}...`);
      let png;
      if (native) { // no local server in the mobile app; Capacitor's fetch is native, so CORS does not apply
        png = await playerSkin(name, fetch).catch(() => { throw new Error(SKIN_ERRORS.offline); });
        if (!png) throw new Error(SKIN_ERRORS.missing(name));
      } else {
        const res = await fetch(`/skin/${name}`);
        if (!res.ok) throw new Error(await res.text());
        png = await res.blob();
      }
      await setSkin(new File([png], `${name}.png`, { type: 'image/png' }));
      ui.say(`Loaded the skin of ${name}.`);
    }), pickCape: (f) => run(() => setCape(f)),
    removeCape() { cape = null; stage.setCape(null); sendCape(); ui.setCapeInfo('none'); },
    defaultSkin() { skin = defaultSkin(); pushSkin(); ui.setSkinInfo('built-in default'); },
    pickBackground: (f) => run(() => setBackground(f)),
    pose: (name) => poser.trigger(name),
    toggleRecord, exportSettings() { download(new Blob([exportSettings(settings)], { type: 'application/json' }), 'blocktuber-settings.json'); },
    importText: (text) => run(() => importText(text)),
    resetSettings() { replaceSettings(mergeSettings(null)); applyAll(); ui.say('Settings reset to defaults.'); },
    async copyOverlayUrl() {
      const url = `${location.origin}/?overlay`;
      try { await navigator.clipboard.writeText(url); ui.say(`Copied ${url}`); } catch { ui.say(`Copy failed. Use this address: ${url}`, true); }
    },
  } });

  const run = async (fn) => { try { await fn(); } catch (e) { ui.say(e?.message || String(e), true); } };

  function replaceSettings(next) {
    for (const k in next) {
      const cur = settings[k];
      if (cur && next[k] && typeof cur === 'object' && !Array.isArray(cur) && k !== 'faces') Object.assign(cur, next[k]);
      else settings[k] = next[k];
    }
  }

  function pushSkin() {
    stage.setSkin({ data: skin.data, slim: settings.slim ?? skin.slim });
    sendSkin();
  }
  function applyBg() {
    const { mode, color } = settings.background;
    background.apply({ mode, color: mode === 'chroma' ? DEFAULTS.background.color : color });
  }
  function applyAll() {
    stage.setCamera(settings.camera);
    stage.setFaces(settings.faces);
    stage.setNametag(settings.nametag);
    smooth = createRigSmoother(settings.smoothing);
    applyBg();
    pushSkin();
    sendLook();
    syncMic();
    ui.refresh();
    save();
  }

  function changed(key) {
    if (key === 'camera') { stage.setCamera(settings.camera); sendLook(); }
    else if (key === 'nametag') { stage.setNametag(settings.nametag); sendLook(); }
    else if (key === 'faces') { stage.setFaces(settings.faces); sendLook(); }
    else if (key === 'background') applyBg();
    else if (key === 'smoothing') smooth = createRigSmoother(settings.smoothing);
    else if (key === 'slim') pushSkin();
    else if (key === 'mouthSource') syncMic();
    else if (key === 'trackPose' && settings.trackPose && status === 'running' && !startedWithPose) ui.say('Arm tracking starts with the next webcam start.');
    save();
  }

  async function setSkin(file, img) {
    skin = normalizeSkin(img ?? await readImage(file));
    pushSkin();
    ui.setSkinInfo(file.name);
  }
  async function setCape(file) {
    const img = await readImage(file);
    if (img.width !== 64 || img.height !== 32) throw new Error(`A cape must be a 64x32 PNG, this one is ${img.width}x${img.height}.`);
    cape = { width: 64, height: 32, data: img.data };
    stage.setCape(cape);
    sendCape();
    ui.setCapeInfo(file.name);
  }
  function setBackground(file) {
    background.setMedia(file);
    settings.background.mode = 'image';
    applyBg();
    save();
    ui.refresh();
    ui.setBgInfo(file.name);
  }
  function importText(text) {
    let next;
    try { next = importSettings(text); } catch { throw new Error('That file is not valid settings JSON.'); }
    replaceSettings(next);
    applyAll();
    ui.say('Settings imported.');
  }

  async function handleFile(file) {
    await run(async () => {
      const type = fileType(file);
      if (type === 'application/json') return importText(await file.text());
      if (type.startsWith('video/')) return setBackground(file);
      if (!type.startsWith('image/')) throw new Error(`"${file.name}" is not supported. Drop a skin PNG (64x64), a cape PNG (64x32), a settings .json, or an image or video for the background.`);
      if (type === 'image/png') {
        const img = await readImage(file);
        if (img.width === 64 && img.height === 64) return setSkin(file, img);
        if (img.width === 64 && img.height === 32) return /cape/i.test(file.name) ? setCape(file) : setSkin(file, img);
      }
      setBackground(file);
    });
  }

  function onResult(r) {
    rawFace = solveFace(r.face, { mirror: settings.mirror }) ?? rawFace; // no face: keep the last good pose
    arms = (r.pose && solvePose(r.pose, { mirror: settings.mirror })) || null;
  }

  function setStatus(s, message, detail) {
    status = s;
    state.tracking = s === 'running';
    ui.setWebcam(s, message, detail);
  }

  async function toggleWebcam() {
    if (status === 'starting' || status === 'running') {
      startId++;
      tracker?.stop();
      rawFace = arms = null;
      return setStatus('idle');
    }
    const my = ++startId;
    setStatus('starting', 'Starting. Opening the camera and loading the tracking models. The first start can take several seconds.');
    try {
      const { createTracker } = await import('./tracking.js');
      if (my !== startId) return;
      tracker ??= createTracker({ video: ui.video, onResult });
      startedWithPose = settings.trackPose;
      await tracker.start({ pose: settings.trackPose });
      if (my === startId) setStatus('running');
    } catch (e) {
      if (my !== startId) return;
      tracker?.stop();
      rawFace = arms = null;
      const x = explain(e, 'camera');
      setStatus('error', x.text, x.detail);
    }
  }

  function calibrate() {
    if (status !== 'running' || !rawFace) return ui.say('No face yet. Start the webcam and look at the camera first.', true);
    calibration.set(rawFace);
    ui.say('Calibrated. Your current head position is now the neutral pose.');
  }

  async function syncMic() {
    const need = settings.mouthSource !== 'face';
    if (need && !micOn) {
      try { await mic.start(); micOn = true; ui.setMic('on'); }
      catch (e) { ui.setMic('error', explain(e, 'microphone').text); }
    } else if (!need && micOn) {
      mic.stop();
      micOn = micLevel = 0;
      ui.setMic('off');
    }
  }

  async function toggleRecord() {
    if (!recorder.recording) {
      try { recorder.start(); ui.setRecording(true); ui.say(mic.stream ? 'Recording with microphone audio.' : 'Recording video only. Set the mouth source to mic or both to include audio.'); }
      catch (e) { ui.say(`Could not start recording: ${e.message}`, true); }
      return;
    }
    const blob = await recorder.stop();
    ui.setRecording(false);
    if (!blob?.size) return ui.say('The recording was empty, nothing was saved.', true);
    download(blob, `blocktuber-${new Date().toISOString().replace(/\D/g, '').slice(0, 14)}.webm`);
    ui.say('Recording saved to your downloads.');
  }

  function frame(dt, t) {
    const rig = neutralRig();
    let faceMouth = 0;
    if (status === 'running') {
      if (rawFace) {
        const f = calibration.apply(rawFace), g = settings.headGain;
        rig.head = { yaw: f.head.yaw * g, pitch: f.head.pitch * g, roll: f.head.roll * g };
        rig.blinkL = f.blinkL; rig.blinkR = f.blinkR;
        faceMouth = f.mouth;
      }
      if (settings.trackPose && arms) {
        if (arms.armL) rig.armL = arms.armL;
        if (arms.armR) rig.armR = arms.armR;
      }
    }
    micLevel = micOn ? mic.level() : 0;
    const micMouth = Math.min(1, micLevel * settings.micGain);
    const src = settings.mouthSource;
    rig.mouth = src === 'face' ? faceMouth : src === 'mic' ? micMouth : Math.max(faceMouth, micMouth);
    const out = poser.apply(smooth(rig, dt), dt, t);
    state.rig = out;
    stage.showRig(out);
    if (t - lastSent >= 1 / 30) { lastSent = t; relay.send({ type: 'rig', rig: out }); }
    ui.setMicLevel(micLevel, micOn);
  }

  document.getElementById('boot')?.remove();
  applyAll();
  runLoop(frame);
}

if (overlayMode) startOverlay(); else startStudio();
