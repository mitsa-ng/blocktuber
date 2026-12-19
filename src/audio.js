export function createMic() {
  let stream = null, ctx = null, analyser = null, buf = null;

  async function start(deviceId) {
    stop();
    const s = await navigator.mediaDevices.getUserMedia({
      audio: { ...(deviceId ? { deviceId: { exact: deviceId } } : {}), echoCancellation: true, noiseSuppression: true },
    });
    stream = s;
    ctx = new AudioContext();
    analyser = ctx.createAnalyser();
    analyser.fftSize = 1024;
    ctx.createMediaStreamSource(s).connect(analyser);
    buf = new Float32Array(analyser.fftSize);
  }

  function stop() {
    stream?.getTracks().forEach((t) => t.stop());
    ctx?.close();
    stream = ctx = analyser = buf = null;
  }

  function level() {
    if (!analyser) return 0;
    analyser.getFloatTimeDomainData(buf);
    let sum = 0;
    for (const v of buf) sum += v * v;
    // speech RMS is ~0.02-0.2; x5 maps it onto 0..1
    return Math.min(1, Math.sqrt(sum / buf.length) * 5);
  }

  return { start, stop, level, get stream() { return stream; } };
}
