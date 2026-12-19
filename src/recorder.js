export function createRecorder(canvas, getAudioStream) {
  let mr = null, videoStream = null, chunks = [];

  return {
    get recording() { return mr !== null; },
    start() {
      if (mr) return;
      videoStream = canvas.captureStream(30);
      const stream = new MediaStream(videoStream.getVideoTracks());
      getAudioStream?.()?.getAudioTracks().forEach((t) => stream.addTrack(t));
      const mimeType = ['video/webm;codecs=vp9,opus', 'video/webm;codecs=vp8,opus'].find((m) => MediaRecorder.isTypeSupported(m));
      chunks = [];
      mr = new MediaRecorder(stream, mimeType ? { mimeType } : undefined);
      mr.ondataavailable = (e) => { if (e.data.size) chunks.push(e.data); };
      mr.start(1000);
    },
    stop() {
      if (!mr) return Promise.resolve(null);
      const rec = mr;
      return new Promise((resolve) => {
        // 'stop' fires after the final dataavailable
        rec.onstop = () => {
          videoStream.getTracks().forEach((t) => t.stop()); // mic tracks belong to the mic, left running
          mr = null;
          resolve(new Blob(chunks, { type: rec.mimeType || 'video/webm' }));
        };
        rec.stop();
      });
    },
  };
}
