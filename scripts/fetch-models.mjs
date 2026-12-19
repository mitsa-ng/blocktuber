import { existsSync, mkdirSync, renameSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const dir = join(dirname(fileURLToPath(import.meta.url)), '..', 'models');
const base = 'https://storage.googleapis.com/mediapipe-models';
const models = {
  'face_landmarker.task': `${base}/face_landmarker/face_landmarker/float16/1/face_landmarker.task`,
  'pose_landmarker_lite.task': `${base}/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task`,
};

mkdirSync(dir, { recursive: true });
try {
  for (const [name, url] of Object.entries(models)) {
    const file = join(dir, name);
    if (existsSync(file)) { console.log(`skip ${name} (exists)`); continue; }
    const res = await fetch(url);
    if (!res.ok) throw new Error(`${url} -> HTTP ${res.status}`);
    const buf = Buffer.from(await res.arrayBuffer());
    writeFileSync(`${file}.tmp`, buf);
    renameSync(`${file}.tmp`, file);
    console.log(`downloaded ${name} (${buf.length} bytes)`);
  }
} catch (e) {
  console.error(`fetch-models failed: ${e.message}`);
  process.exit(1);
}
