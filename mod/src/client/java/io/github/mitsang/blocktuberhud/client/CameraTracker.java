package io.github.mitsang.blocktuberhud.client;

import static org.bytedeco.opencv.global.opencv_core.BORDER_CONSTANT;
import static org.bytedeco.opencv.global.opencv_core.CV_32F;
import static org.bytedeco.opencv.global.opencv_core.CV_64F;
import static org.bytedeco.opencv.global.opencv_core.copyMakeBorder;
import static org.bytedeco.opencv.global.opencv_dnn.blobFromImage;
import static org.bytedeco.opencv.global.opencv_dnn.readNetFromTFLite;
import static org.bytedeco.opencv.global.opencv_imgproc.INTER_LINEAR;
import static org.bytedeco.opencv.global.opencv_imgproc.WARP_INVERSE_MAP;
import static org.bytedeco.opencv.global.opencv_imgproc.warpAffine;

import io.github.mitsang.blocktuberhud.FaceMath;
import io.github.mitsang.blocktuberhud.TrackingMessage.Rig;
import java.io.IOException;
import java.io.InputStream;
import java.nio.DoubleBuffer;
import java.nio.FloatBuffer;
import java.util.function.Consumer;
import org.bytedeco.javacpp.BytePointer;
import org.bytedeco.javacpp.PointerScope;
import org.bytedeco.opencv.opencv_core.Mat;
import org.bytedeco.opencv.opencv_core.MatVector;
import org.bytedeco.opencv.opencv_core.Scalar;
import org.bytedeco.opencv.opencv_core.Size;
import org.bytedeco.opencv.opencv_core.StringVector;
import org.bytedeco.opencv.opencv_dnn.Net;
import org.bytedeco.opencv.opencv_videoio.VideoCapture;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the first camera on a daemon thread and runs MediaPipe's face models (the ones the BlockTuber app uses) through
 * OpenCV, producing head, blink, mouth and upper arms like the app: mirrored, head calibrated on the first face, smoothed.
 * The pose model's own body detector uses sparse weights OpenCV cannot read, so the body crop starts from the face instead.
 */
final class CameraTracker {
	private static final Logger LOG = LoggerFactory.getLogger("blocktuberhud");
	private static final double HALF_LIFE = 0.08; // seconds, the app's default smoothing
	private final Consumer<Rig> sink;
	private final Thread thread = new Thread(this::run, "blocktuberhud-camera");
	private volatile boolean stopped;
	private volatile @Nullable String error;

	private Net detector, landmarker, blendshapes, pose;
	private FaceMath.@Nullable Roi roi, poseRoi;
	private float @Nullable [] neutral, smoothed;
	private long lastNanos;

	CameraTracker(Consumer<Rig> sink) {
		this.sink = sink;
		thread.setDaemon(true);
		thread.start();
	}

	/** Why the camera is not tracking, or null. */
	@Nullable String error() {
		return error;
	}

	void stop() {
		stopped = true;
	}

	private void run() {
		try {
			detector = net("face_detector.tflite");
			landmarker = net("face_landmarks_detector.tflite");
			blendshapes = net("face_blendshapes.tflite");
			pose = net("pose_landmarks_detector.tflite");
		} catch (Throwable t) { // UnsatisfiedLinkError on a platform without bundled OpenCV
			LOG.warn("camera tracking unavailable", t);
			error = "OpenCV could not load: " + t;
			return;
		}
		Mat frame = new Mat();
		while (!stopped) {
			// macOS asks for camera access on the first try and that try fails, so keep retrying
			VideoCapture camera = new VideoCapture(0);
			if (!camera.isOpened()) {
				error = "No camera, or camera access was denied";
				camera.release();
				sleep(3000);
				continue;
			}
			error = null;
			LOG.info("camera tracking started");
			while (!stopped && camera.read(frame) && !frame.empty()) {
				try (PointerScope scope = new PointerScope()) { // frees each frame's native Mats now, not at GC
					track(frame);
				} catch (RuntimeException e) {
					LOG.debug("camera frame skipped", e);
					roi = null;
					poseRoi = null;
				}
			}
			camera.release();
			if (!stopped) {
				error = "The camera stopped sending frames";
				sleep(3000);
			}
		}
		LOG.info("camera tracking stopped");
	}

	private void track(Mat frame) {
		if (roi == null) roi = detect(frame);
		if (roi == null) return;
		float[] p = landmarks(frame, roi);
		if (p == null) {
			roi = null;
			return;
		}
		roi = FaceMath.fromLandmarks(p);

		Mat in = new Mat(new int[] {1, FaceMath.BLEND_SUBSET.length, 2}, CV_32F);
		FloatBuffer b = in.createBuffer();
		for (int i : FaceMath.BLEND_SUBSET) b.put(p[i * 3]).put(p[i * 3 + 1]);
		blendshapes.setInput(in);
		float[] scores = floats(blendshapes.forward());

		float[] head = FaceMath.head(p, true);
		// mirrored like the app's default: the person's right eye drives the figure's left one
		float[] arms = arms(frame);
		float[] v = {head[0], head[1], head[2], scores[FaceMath.EYE_BLINK_RIGHT], scores[FaceMath.EYE_BLINK_LEFT], scores[FaceMath.JAW_OPEN],
			arms[0], arms[1], arms[2], arms[3]};
		if (neutral == null) neutral = v.clone();
		for (int i = 0; i < 3; i++) v[i] -= neutral[i];
		long now = System.nanoTime();
		float a = smoothed == null ? 1 : (float) (1 - Math.pow(0.5, (now - lastNanos) / 1e9 / HALF_LIFE));
		if (smoothed == null) smoothed = v;
		else for (int i = 0; i < v.length; i++) smoothed[i] += (v[i] - smoothed[i]) * a;
		lastNanos = now;
		float[] s = smoothed;
		if (!stopped) sink.accept(new Rig(s[0], s[1], s[2], 0, 0, s[6], s[7], s[8], s[9], 0, 0, clamp(s[3]), clamp(s[4]), clamp(s[5])));
	}

	private FaceMath.@Nullable Roi detect(Mat frame) {
		int w = frame.cols(), h = frame.rows(), side = Math.max(w, h), ox = (side - w) / 2, oy = (side - h) / 2;
		Mat square = new Mat();
		copyMakeBorder(frame, square, oy, side - h - oy, ox, side - w - ox, BORDER_CONSTANT, new Scalar(0.0));
		detector.setInput(blobFromImage(square, 1 / 127.5, new Size(128, 128), new Scalar(127.5, 127.5, 127.5, 0), true, false, CV_32F));
		MatVector out = new MatVector();
		detector.forward(out, new StringVector("regressors", "classificators"));
		return FaceMath.detect(floats(out.get(0)), floats(out.get(1)), side, ox, oy);
	}

	/** armL x, z and armR x, z (0 when an arm is not seen), from the pose model on a body crop that follows the last pose or starts from the face. */
	private float[] arms(Mat frame) {
		if (poseRoi == null) poseRoi = FaceMath.bodyFromFace(roi);
		pose.setInput(blobFromImage(crop(frame, poseRoi), 1 / 255.0, new Size(256, 256), new Scalar(0.0), true, false, CV_32F));
		MatVector out = new MatVector();
		pose.forward(out, new StringVector("Identity", "Identity_1", "Identity_4"));
		if (floats(out.get(1))[0] < 0) { // presence logit
			poseRoi = null;
			return new float[4];
		}
		float[] lm = floats(out.get(0)), world = floats(out.get(2));
		double[] m = poseRoi.toImage(256);
		float[] arms = FaceMath.arms(lm, world, poseRoi.rotation(), true);
		poseRoi = FaceMath.bodyFromPose(lm, m);
		return arms;
	}

	private static Mat crop(Mat frame, FaceMath.Roi r) {
		Mat affine = new Mat(2, 3, CV_64F);
		((DoubleBuffer) affine.createBuffer()).put(r.toImage(256));
		Mat crop = new Mat();
		warpAffine(frame, crop, affine, new Size(256, 256), INTER_LINEAR | WARP_INVERSE_MAP, BORDER_CONSTANT, new Scalar(0.0));
		return crop;
	}

	/** The 478 landmarks (x, y, z) in image pixels, or null when the crop holds no face. */
	private float @Nullable [] landmarks(Mat frame, FaceMath.Roi r) {
		double[] m = r.toImage(256);
		landmarker.setInput(blobFromImage(crop(frame, r), 1 / 255.0, new Size(256, 256), new Scalar(0.0), true, false, CV_32F));
		MatVector out = new MatVector();
		landmarker.forward(out, new StringVector("Identity", "Identity_1"));
		if (floats(out.get(1))[0] < 0) return null; // presence logit, sigmoid < 0.5
		float[] p = floats(out.get(0));
		double k = r.size() / 256;
		for (int i = 0; i < FaceMath.LANDMARKS; i++) {
			float u = p[i * 3], v = p[i * 3 + 1];
			p[i * 3] = (float) (m[0] * u + m[1] * v + m[2]);
			p[i * 3 + 1] = (float) (m[3] * u + m[4] * v + m[5]);
			p[i * 3 + 2] *= (float) k;
		}
		return p;
	}

	private static Net net(String name) throws IOException {
		try (InputStream in = CameraTracker.class.getResourceAsStream("/assets/blocktuberhud/models/" + name)) {
			if (in == null) throw new IOException("missing model " + name);
			byte[] bytes = in.readAllBytes();
			return readNetFromTFLite(new BytePointer(bytes), bytes.length);
		}
	}

	private static float[] floats(Mat m) {
		FloatBuffer b = m.createBuffer();
		float[] a = new float[b.remaining()];
		b.get(a);
		return a;
	}

	private static float clamp(float v) {
		return Math.max(0, Math.min(1, v));
	}

	private static void sleep(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
