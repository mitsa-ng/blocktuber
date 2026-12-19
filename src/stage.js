import * as THREE from 'three';
import { createAvatar } from './model.js';
import { createNametag } from './nametag.js';
import { createExpression, buildFacePatch, defaultFaceConfig } from './faces.js';
import { defaultSkin } from './skin.js';

// Shared by the studio page and the overlay page: one scene, one face-patch code path.
export function createStage(canvas) {
  const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true });
  renderer.setClearColor(0x000000, 0);
  const scene = new THREE.Scene();
  const camera = new THREE.PerspectiveCamera(30, 1, 1, 1000);
  const avatar = createAvatar();
  const nametag = createNametag();
  nametag.sprite.position.set(0, 36, 0);
  scene.add(avatar.root, nametag.sprite);

  const expression = createExpression();
  const force = { blink: false, mouth: false }; // face dialog preview
  let skin = defaultSkin(), faces = defaultFaceConfig();

  function setCamera({ distance, height, fov }) {
    camera.fov = fov;
    camera.position.set(0, height, distance);
    camera.lookAt(0, height, 0);
    camera.updateProjectionMatrix();
  }

  function resize() {
    const w = Math.max(1, window.innerWidth), h = Math.max(1, window.innerHeight);
    renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
  }
  window.addEventListener('resize', resize);
  resize();

  return {
    renderer, scene, camera, avatar, force,
    get skin() { return skin; },
    get faces() { return faces; },
    setCamera,
    setSkin(s) { avatar.setSkin(s); skin = s; },
    setCape: (c) => avatar.setCape(c),
    setFaces(cfg) { faces = cfg ?? defaultFaceConfig(); },
    setNametag({ text, visible }) { nametag.setText(visible ? text : ''); },
    showRig(rig) {
      avatar.applyRig(rig);
      const e = expression(rig);
      if (force.blink) e.blinkL = e.blinkR = true;
      if (force.mouth) e.mouth = true;
      avatar.setFacePatch(buildFacePatch(skin, faces, e));
    },
    render() { renderer.render(scene, camera); },
  };
}
