import { FilesetResolver, FaceLandmarker, PoseLandmarker } from '@mediapipe/tasks-vision';

const WASM = '/node_modules/@mediapipe/tasks-vision/wasm';
const baseOptions = (path) => ({ modelAssetPath: path, delegate: 'GPU' });

export function createTracker({ video, onResult }) {
  let stream = null, face = null, pose = null, running = false, token = 0;

  async function start({ deviceId, pose: withPose = true } = {}) {
    stop();
    const my = ++token;
    // getUserMedia / model-load errors propagate unchanged so the UI can show them
    const media = await navigator.mediaDevices.getUserMedia({
      video: { ...(deviceId ? { deviceId: { exact: deviceId } } : {}), width: { ideal: 1280 }, height: { ideal: 720 } },
      audio: false,
    });
    try {
      if (my !== token) throw new Error('Tracking start was cancelled');
      video.srcObject = media;
      await video.play();
      const fileset = await FilesetResolver.forVisionTasks(WASM);
      face ??= await FaceLandmarker.createFromOptions(fileset, {
        baseOptions: baseOptions('/models/face_landmarker.task'),
        runningMode: 'VIDEO', numFaces: 1,
        outputFaceBlendshapes: true, outputFacialTransformationMatrixes: true,
      });
      if (withPose) {
        pose ??= await PoseLandmarker.createFromOptions(fileset, {
          baseOptions: baseOptions('/models/pose_landmarker_lite.task'), runningMode: 'VIDEO', numPoses: 1,
        });
      }
      if (my !== token) throw new Error('Tracking start was cancelled');
    } catch (e) {
      media.getTracks().forEach((t) => t.stop());
      if (my === token) video.srcObject = null;
      throw e;
    }
    stream = media;
    running = true;
    let lastTime = -1;
    const tick = () => {
      if (!running || my !== token) return;
      schedule();
      if (video.currentTime === lastTime || video.readyState < 2) return;
      lastTime = video.currentTime;
      const time = performance.now();
      onResult({ face: face.detectForVideo(video, time), pose: withPose ? pose.detectForVideo(video, time) : null, time });
    };
    const schedule = () => (video.requestVideoFrameCallback ? video.requestVideoFrameCallback(tick) : requestAnimationFrame(tick));
    schedule();
  }

  function stop() {
    token++;
    running = false;
    stream?.getTracks().forEach((t) => t.stop());
    stream = null;
    video.srcObject = null;
  }

  return { start, stop, get running() { return running; } };
}
