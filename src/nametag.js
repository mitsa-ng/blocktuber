import * as THREE from 'three';

const W = 1024, H = 128;

export function createNametag() {
  const canvas = document.createElement('canvas');
  canvas.width = W; canvas.height = H;
  const ctx = canvas.getContext('2d');
  const sprite = new THREE.Sprite(new THREE.SpriteMaterial({ transparent: true }));
  sprite.scale.set(10, (10 * H) / W, 1); // ~10 units wide, same aspect as the canvas
  sprite.visible = false;
  const family = 'ui-monospace, SFMono-Regular, Menlo, Consolas, "Liberation Mono", monospace';

  return {
    sprite,
    setText(text) {
      sprite.material.map?.dispose();
      sprite.material.map = null;
      sprite.visible = !!text;
      sprite.material.needsUpdate = true;
      if (!text) return;
      ctx.clearRect(0, 0, W, H);
      let size = 72;
      ctx.font = `bold ${size}px ${family}`;
      const maxW = W - 80;
      if (ctx.measureText(text).width > maxW) {
        size = Math.max(16, Math.floor((size * maxW) / ctx.measureText(text).width));
        ctx.font = `bold ${size}px ${family}`;
      }
      const w = Math.min(W, ctx.measureText(text).width + 60);
      ctx.fillStyle = 'rgba(0,0,0,0.55)';
      ctx.beginPath();
      ctx.roundRect((W - w) / 2, 8, w, H - 16, 20);
      ctx.fill();
      ctx.fillStyle = '#fff';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(text, W / 2, H / 2 + 2);
      const tex = new THREE.CanvasTexture(canvas);
      tex.colorSpace = THREE.SRGBColorSpace;
      sprite.material.map = tex;
    },
  };
}
