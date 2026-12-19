// Usage: node scripts/mobile.mjs <android|ios>
// Builds www/ (the page plus the files its import map needs) and a synced native project for the platform.
import { cpSync, rmSync, existsSync, readFileSync, writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';

const platform = process.argv[2];
if (platform !== 'android' && platform !== 'ios') { console.error('usage: node scripts/mobile.mjs <android|ios>'); process.exit(1); }
const run = (cmd, ...args) => execFileSync(cmd, args, { stdio: 'inherit' });

run('node', 'scripts/fetch-models.mjs');
rmSync('www', { recursive: true, force: true });
for (const f of [
  'index.html', 'src', 'models/face_landmarker.task', 'models/pose_landmarker_lite.task',
  'node_modules/three/build/three.module.js', 'node_modules/three/build/three.core.js',
  'node_modules/@mediapipe/tasks-vision/vision_bundle.mjs', 'node_modules/@mediapipe/tasks-vision/wasm',
  'node_modules/lil-gui/dist/lil-gui.esm.js',
]) cpSync(f, `www/${f}`, { recursive: true });

const fresh = !existsSync(platform);
if (fresh) run('npx', 'cap', 'add', platform);
if (fresh && platform === 'android') {
  const file = 'android/app/src/main/AndroidManifest.xml';
  const perms = ['CAMERA', 'RECORD_AUDIO', 'MODIFY_AUDIO_SETTINGS'].map((p) => `    <uses-permission android:name="android.permission.${p}" />\n`).join('');
  writeFileSync(file, readFileSync(file, 'utf8').replace('</manifest>', `${perms}</manifest>`));
}
if (fresh && platform === 'ios') {
  const plist = 'ios/App/App/Info.plist';
  run('plutil', '-insert', 'NSCameraUsageDescription', '-string', 'The camera tracks your face and arms to move the avatar. Video stays on this device.', plist);
  run('plutil', '-insert', 'NSMicrophoneUsageDescription', '-string', 'The microphone level opens the avatar\'s mouth and is recorded when you record a video.', plist);
}
run('npx', 'cap', 'sync', platform);
