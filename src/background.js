import * as THREE from 'three';

export function createBackground(scene) {
  let cfg = { mode: 'chroma', color: '#00ff00' };
  let tex = null, url = null, video = null, token = 0;

  const refresh = () => {
    scene.background = cfg.mode === 'image' && tex ? tex : new THREE.Color(cfg.color);
  };
  const clear = () => {
    token++;
    tex?.dispose();
    if (video) { video.pause(); video.removeAttribute('src'); video.load(); }
    if (url) URL.revokeObjectURL(url);
    tex = url = video = null;
  };

  return {
    apply(next) {
      cfg = { ...cfg, ...next };
      refresh();
    },
    setMedia(file) {
      clear();
      if (file) {
        const my = token;
        url = URL.createObjectURL(file);
        if (file.type.startsWith('video/')) {
          video = document.createElement('video');
          Object.assign(video, { src: url, muted: true, loop: true, playsInline: true });
          video.play().catch(() => {});
          tex = new THREE.VideoTexture(video);
          tex.colorSpace = THREE.SRGBColorSpace;
        } else {
          new THREE.TextureLoader().load(url, (t) => {
            if (my !== token) return t.dispose(); // replaced while loading
            t.colorSpace = THREE.SRGBColorSpace;
            tex = t;
            refresh();
          });
        }
      }
      refresh();
    },
  };
}
