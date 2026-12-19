import GUI from 'lil-gui';
import { defaultFaceConfig } from './faces.js';

const el = (tag, props = {}, ...kids) => {
  const e = Object.assign(document.createElement(tag), props);
  e.append(...kids);
  return e;
};
const aria = (e, attrs) => { for (const k in attrs) e.setAttribute(k, attrs[k]); return e; };
const pretty = (s) => { const t = s.replace(/([A-Z])/g, ' $1').toLowerCase(); return t[0].toUpperCase() + t.slice(1); };
const toHex = ([r, g, b]) => `#${[r, g, b].map((n) => n.toString(16).padStart(2, '0')).join('')}`;
const toRgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16));
const pick = (accept) => new Promise((resolve) => {
  const input = el('input', { type: 'file', accept });
  input.onchange = () => resolve(input.files[0] ?? null);
  input.oncancel = () => resolve(null);
  input.click();
});

const TARGETS = [['eyeL', 'Left eye', 'L'], ['eyeR', 'Right eye', 'R'], ['mouth', 'Mouth', 'M']];
const WEBCAM = {
  idle: ['Start webcam', 'Webcam is off. Poses and idle motion still play.'],
  starting: ['Cancel start', ''],
  running: ['Stop webcam', 'Webcam is on. Look straight ahead and press C to set your neutral pose.'],
  error: ['Try again', ''],
};

export function createUI({ settings, stage, poseNames, actions }) {
  // ---- toolbar and preview
  const webcamBtn = el('button', { className: 'primary', type: 'button' });
  const webcamState = aria(el('p', { className: 'state' }), { 'aria-live': 'polite' });
  const webcamDetail = el('p', { className: 'detail' });
  const toast = aria(el('p', { className: 'toast' }), { 'aria-live': 'polite' });
  const previewToggle = el('input', { type: 'checkbox', checked: true });
  const video = el('video', { muted: true, playsInline: true });
  const preview = el('div', { className: 'preview ui', hidden: true }, video);
  document.body.append(
    el('div', { className: 'panel ui', id: 'toolbar' },
      webcamBtn, webcamState, webcamDetail,
      el('label', { className: 'check' }, previewToggle, ' Show webcam preview'), toast),
    preview,
  );
  webcamBtn.onclick = () => actions.toggleWebcam();
  previewToggle.onchange = () => preview.classList.toggle('off', !previewToggle.checked);

  let toastTimer;
  function say(text, isError = false) {
    clearTimeout(toastTimer);
    toast.textContent = text;
    toast.classList.toggle('error', isError);
    if (!isError) toastTimer = setTimeout(() => { toast.textContent = ''; }, 8000);
  }

  function setWebcam(s, message, detail) {
    webcamBtn.textContent = WEBCAM[s][0];
    webcamState.textContent = message ?? WEBCAM[s][1];
    webcamState.classList.toggle('error', s === 'error');
    webcamDetail.textContent = detail ? `Details: ${detail}` : '';
    preview.hidden = s !== 'starting' && s !== 'running';
  }
  setWebcam('idle');

  // ---- drop hint
  const drop = el('div', { id: 'drop', hidden: true }, 'Drop a skin PNG, cape PNG, settings JSON, or a background image or video');
  document.body.append(drop);
  let depth = 0;
  const hasFiles = (e) => e.dataTransfer?.types?.includes('Files');
  addEventListener('dragenter', (e) => { if (hasFiles(e)) { e.preventDefault(); depth++; drop.hidden = false; } });
  addEventListener('dragover', (e) => { if (hasFiles(e)) e.preventDefault(); });
  addEventListener('dragleave', () => { depth = Math.max(0, depth - 1); if (!depth) drop.hidden = true; });
  addEventListener('drop', (e) => {
    if (!hasFiles(e)) return;
    e.preventDefault();
    depth = 0;
    drop.hidden = true;
    for (const f of e.dataTransfer.files) actions.handleFile(f);
  });

  // ---- control panel
  const gui = new GUI({ title: 'BlockTuber' });
  if (matchMedia('(max-width: 600px)').matches) gui.close(); // on a phone the open panel would cover the avatar
  gui.domElement.classList.add('ui');
  const folder = (name, open = false) => { const f = gui.addFolder(name); if (!open) f.close(); return f; };
  const button = (f, name, fn) => f.add({ fn }, 'fn').name(name);
  const note = (f, text) => { const p = el('p', { className: 'note', textContent: text }); f.$children.append(p); return p; };
  const bind = (f, obj, key, name, change, ...args) => f.add(obj, key, ...args).name(name).onChange(() => actions.changed(change));

  const fSkin = folder('Skin', true);
  const skinNote = note(fSkin, 'Skin: built-in default');
  button(fSkin, 'Load skin PNG', async () => { const f = await pick('image/png'); if (f) actions.pickSkin(f); });
  const player = { name: '' };
  fSkin.add(player, 'name').name('Player name');
  button(fSkin, 'Load player skin', () => actions.playerSkin(player.name.trim()));
  const armsProxy = { arms: 'auto' };
  const armsCtl = fSkin.add(armsProxy, 'arms', { Auto: 'auto', Classic: 'classic', Slim: 'slim' }).name('Arms').onChange((v) => {
    settings.slim = v === 'auto' ? null : v === 'slim';
    actions.changed('slim');
  });
  const capeNote = note(fSkin, 'Cape: none');
  button(fSkin, 'Load cape PNG', async () => { const f = await pick('image/png'); if (f) actions.pickCape(f); });
  button(fSkin, 'Remove cape', () => actions.removeCape());
  button(fSkin, 'Use default skin', () => actions.defaultSkin());
  note(fSkin, 'The skin, cape and background file are not saved between sessions.');

  const fTrack = folder('Tracking');
  bind(fTrack, settings, 'mirror', 'Mirror', 'mirror');
  bind(fTrack, settings, 'trackPose', 'Track arms', 'trackPose');
  bind(fTrack, settings, 'smoothing', 'Smoothing', 'smoothing', 0, 1, 0.01);
  bind(fTrack, settings, 'headGain', 'Head strength', 'headGain', 0, 3, 0.05);
  button(fTrack, 'Calibrate (C)', () => actions.calibrate());

  const fMouth = folder('Mouth');
  bind(fMouth, settings, 'mouthSource', 'Source', 'mouthSource', { Face: 'face', Mic: 'mic', Both: 'both' });
  bind(fMouth, settings, 'micGain', 'Mic gain', 'micGain', 0, 10, 0.1);
  const meterBar = el('div', { className: 'bar' });
  const meter = aria(el('div', { className: 'meter' }, meterBar), { role: 'meter', 'aria-label': 'Mic level', 'aria-valuemin': 0, 'aria-valuemax': 100, 'aria-valuenow': 0 });
  const micStatus = el('p', { className: 'note' });
  fMouth.$children.append(meter, micStatus);
  function setMic(s, msg) {
    micStatus.textContent = s === 'on' ? 'Microphone is on.' : s === 'error' ? msg : 'Microphone is off. It starts when the source is mic or both.';
    micStatus.classList.toggle('error', s === 'error');
  }
  setMic('off');
  let lastMeter = -1;
  function setMicLevel(level, on) {
    const v = on ? Math.round(level * 100) : 0;
    if (v === lastMeter) return;
    lastMeter = v;
    meterBar.style.width = `${v}%`;
    meter.setAttribute('aria-valuenow', v);
  }

  const fFace = folder('Face pixels');
  button(fFace, 'Edit eyes and mouth', () => openFaces());

  const fPose = folder('Poses');
  const poseCtl = poseNames.map((n, i) => button(fPose, `${pretty(n)}${i < 9 ? ` (${i + 1})` : ''}`, () => setPose(n)));
  button(fPose, 'Stop pose (0)', () => setPose(null));
  function setPose(name) {
    actions.pose(name);
    poseNames.forEach((n, i) => {
      const on = n === name;
      poseCtl[i].name(`${pretty(n)}${i < 9 ? ` (${i + 1})` : ''}${on ? ' on' : ''}`);
      poseCtl[i].domElement.classList.toggle('active', on);
    });
  }

  const fBg = folder('Background');
  bind(fBg, settings.background, 'mode', 'Mode', 'background', { 'Chroma green': 'chroma', Color: 'color', 'Image or video': 'image' });
  fBg.addColor(settings.background, 'color').name('Color').onChange(() => actions.changed('background'));
  const bgNote = note(fBg, 'Image or video: none loaded');
  button(fBg, 'Load image or video', async () => { const f = await pick('image/*,video/*'); if (f) actions.pickBackground(f); });

  const fTag = folder('Name tag');
  bind(fTag, settings.nametag, 'text', 'Text', 'nametag');
  bind(fTag, settings.nametag, 'visible', 'Visible', 'nametag');

  const fCam = folder('Camera');
  bind(fCam, settings.camera, 'distance', 'Distance', 'camera', 10, 300, 1);
  bind(fCam, settings.camera, 'height', 'Height', 'camera', -50, 100, 1);
  bind(fCam, settings.camera, 'fov', 'Field of view', 'camera', 10, 90, 1);

  const fOut = folder('Output');
  const recCtl = button(fOut, 'Record', () => actions.toggleRecord());
  button(fOut, 'Copy OBS overlay URL', () => actions.copyOverlayUrl());

  const fSet = folder('Settings');
  button(fSet, 'Export to file', () => actions.exportSettings());
  button(fSet, 'Import from file', async () => { const f = await pick('.json,application/json'); if (f) actions.importText(await f.text()); });
  let resetTimer;
  const resetCtl = button(fSet, 'Reset to defaults', () => {
    if (!resetTimer) {
      resetCtl.name('Press again to confirm reset');
      resetTimer = setTimeout(() => { resetTimer = null; resetCtl.name('Reset to defaults'); }, 4000);
      return;
    }
    clearTimeout(resetTimer);
    resetTimer = null;
    resetCtl.name('Reset to defaults');
    actions.resetSettings();
  });

  const fKeys = folder('Hotkeys');
  note(fKeys, 'H: hide or show all controls. C: calibrate. 1 to 9: poses. 0: stop pose.');

  function refresh() {
    armsProxy.arms = settings.slim === null ? 'auto' : settings.slim ? 'slim' : 'classic';
    armsCtl.updateDisplay();
    gui.controllersRecursive().forEach((c) => c.updateDisplay());
  }

  // ---- face pixels dialog
  let dialog = null, syncFaces = () => {};
  function openFaces() {
    dialog ??= buildFaceDialog();
    syncFaces();
    dialog.showModal();
  }

  function buildFaceDialog() {
    const dlg = aria(el('dialog', { className: 'faces' }), { 'aria-labelledby': 'faces-title' });
    let target = 'eyeL';
    const read = () => settings.faces ?? defaultFaceConfig();
    const write = () => (settings.faces ??= defaultFaceConfig());
    const label = () => TARGETS.find((t) => t[0] === target)[1];

    const cells = Array.from({ length: 64 }, (_, i) => {
      const c = el('button', { type: 'button', className: 'cell', tabIndex: i ? -1 : 0 }, el('span'));
      c.onclick = () => {
        const list = write()[target];
        const at = list.indexOf(i);
        if (at < 0) list.push(i); else list.splice(at, 1);
        actions.changed('faces');
        paint();
      };
      return c;
    });
    const grid = aria(el('div', { className: 'grid' }, ...cells), { role: 'group', 'aria-label': 'Face pixels, 8 rows by 8 columns' });
    grid.addEventListener('focusin', (e) => cells.forEach((c) => { c.tabIndex = c === e.target ? 0 : -1; }));
    grid.addEventListener('keydown', (e) => {
      const d = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -8, ArrowDown: 8 }[e.key];
      const i = cells.indexOf(document.activeElement), n = i + d;
      if (!d || i < 0 || n < 0 || n > 63 || (Math.abs(d) === 1 && n >> 3 !== i >> 3)) return;
      e.preventDefault();
      cells[n].focus();
    });

    function paint() {
      const cfg = read(), px = stage.skin.data;
      cells.forEach((c, i) => {
        const o = ((8 + (i >> 3)) * 64 + 8 + (i & 7)) * 4;
        c.style.backgroundColor = `rgb(${px[o]}, ${px[o + 1]}, ${px[o + 2]})`;
        c.firstChild.textContent = TARGETS.filter((t) => cfg[t[0]].includes(i)).map((t) => t[2]).join('');
        const on = cfg[target].includes(i);
        c.setAttribute('aria-label', `Row ${(i >> 3) + 1}, column ${(i & 7) + 1}, ${label().toLowerCase()} ${on ? 'on' : 'off'}`);
        c.classList.toggle('on', on);
      });
    }

    const radios = TARGETS.map(([key, name]) => {
      const r = el('input', { type: 'radio', name: 'face-target', value: key, checked: key === target });
      r.onchange = () => { target = key; paint(); };
      return el('label', { className: 'check' }, r, ` ${name}`);
    });

    const lidOn = el('input', { type: 'checkbox' });
    const lidColor = el('input', { type: 'color', value: '#e8b894' });
    const mouthColor = el('input', { type: 'color' });
    const setLid = () => { write().lidColor = lidOn.checked ? toRgb(lidColor.value) : null; actions.changed('faces'); };
    lidOn.onchange = setLid;
    lidColor.oninput = () => { lidOn.checked = true; setLid(); };
    mouthColor.oninput = () => { write().mouthColor = toRgb(mouthColor.value); actions.changed('faces'); };
    aria(lidColor, { 'aria-label': 'Lid color' });
    aria(mouthColor, { 'aria-label': 'Mouth color' });

    const blink = el('input', { type: 'checkbox' }), mouth = el('input', { type: 'checkbox' });
    blink.onchange = () => { stage.force.blink = blink.checked; };
    mouth.onchange = () => { stage.force.mouth = mouth.checked; };

    syncFaces = () => {
      const cfg = read();
      lidOn.checked = cfg.lidColor !== null;
      if (cfg.lidColor) lidColor.value = toHex(cfg.lidColor);
      mouthColor.value = toHex(cfg.mouthColor);
      paint();
    };
    dlg.addEventListener('close', () => {
      blink.checked = mouth.checked = stage.force.blink = stage.force.mouth = false;
    });

    const reset = el('button', { type: 'button', textContent: 'Reset to default' });
    reset.onclick = () => { settings.faces = null; actions.changed('faces'); syncFaces(); };
    const close = el('button', { type: 'button', textContent: 'Close', className: 'primary' });
    close.onclick = () => dlg.close();

    dlg.append(
      el('h2', { id: 'faces-title', textContent: 'Face pixels' }),
      el('p', { className: 'note', textContent: 'Pick a target, then select pixels of the 8 by 8 face. Left and right are the avatar\'s own sides, so its left eye is on the right of the grid. Letters mark L, R and M pixels.' }),
      el('fieldset', {}, el('legend', { textContent: 'Target' }), ...radios),
      grid,
      el('div', { className: 'row' }, el('label', { className: 'check' }, lidOn, ' Fixed lid color (off: use the skin pixel above)'), lidColor),
      el('div', { className: 'row' }, el('label', { textContent: 'Mouth color ' }), mouthColor),
      el('fieldset', {}, el('legend', { textContent: 'Preview on the avatar' }),
        el('label', { className: 'check' }, blink, ' Eyes closed'), el('label', { className: 'check' }, mouth, ' Mouth open')),
      el('div', { className: 'row' }, reset, close),
    );
    document.body.append(dlg);
    return dlg;
  }

  // ---- hotkeys (capture: lil-gui stops keydown from bubbling out of its panel, which would kill hotkeys while a panel button has focus)
  addEventListener('keydown', (e) => {
    if (e.ctrlKey || e.metaKey || e.altKey || e.repeat) return;
    if (dialog?.open || (e.target instanceof Element && e.target.closest('input, select, textarea, dialog, [contenteditable]'))) return;
    const k = e.key.toLowerCase();
    if (k === 'h') document.body.classList.toggle('hide-ui');
    else if (k === 'c') actions.calibrate();
    else if (k === '0') setPose(null);
    else if (/^[1-9]$/.test(k) && poseNames[k - 1]) setPose(poseNames[k - 1]);
  }, true);

  return {
    video, say, setWebcam, setMic, setMicLevel, refresh,
    setRecording(on) { recCtl.name(on ? 'Stop recording' : 'Record'); },
    setSkinInfo(name) { skinNote.textContent = `Skin: ${name}`; },
    setCapeInfo(name) { capeNote.textContent = `Cape: ${name}`; },
    setBgInfo(name) { bgNote.textContent = `Image or video: ${name}`; },
  };
}
