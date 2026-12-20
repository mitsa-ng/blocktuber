package io.github.mitsang.blocktuberhud;

/** The MediaPipe face and pose landmarker steps that are plain arithmetic (no OpenCV), so they can be unit tested. Coordinates are image pixels. */
public final class FaceMath {
	/** Landmarks the blendshape model reads, from MediaPipe's face_blendshapes_graph.cc. */
	public static final int[] BLEND_SUBSET = {
		0, 1, 4, 5, 6, 7, 8, 10, 13, 14, 17, 21, 33, 37, 39, 40, 46, 52, 53, 54, 55, 58, 61, 63, 65, 66, 67, 70, 78, 80,
		81, 82, 84, 87, 88, 91, 93, 95, 103, 105, 107, 109, 127, 132, 133, 136, 144, 145, 146, 148, 149, 150, 152, 153, 154, 155, 157, 158, 159, 160,
		161, 162, 163, 168, 172, 173, 176, 178, 181, 185, 191, 195, 197, 234, 246, 249, 251, 263, 267, 269, 270, 276, 282, 283, 284, 285, 288, 291, 293, 295,
		296, 297, 300, 308, 310, 311, 312, 314, 317, 318, 321, 323, 324, 332, 334, 336, 338, 356, 361, 362, 365, 373, 374, 375, 377, 378, 379, 380, 381, 382,
		384, 385, 386, 387, 388, 389, 390, 397, 398, 400, 402, 405, 409, 415, 454, 466, 468, 469, 470, 471, 472, 473, 474, 475, 476, 477};
	public static final int EYE_BLINK_LEFT = 9, EYE_BLINK_RIGHT = 10, JAW_OPEN = 25;
	public static final int LANDMARKS = 478;
	private static final double[] ANCHORS = anchors();

	/** A square crop of the image: centre, side and rotation (radians, image y down). */
	public record Roi(double cx, double cy, double size, double rotation) {
		/** 2x3 affine, row major, taking pixel (u, v) of an n x n crop to the image. */
		public double[] toImage(int n) {
			double c = Math.cos(rotation), s = Math.sin(rotation), k = size / n, h = n / 2.0;
			return new double[] {c * k, -s * k, cx - (c * h - s * h) * k, s * k, c * k, cy - (s * h + c * h) * k};
		}
	}

	/** BlazeFace short range anchor centres (896, normalised): strides 8 (2 per cell) and 16 (6 per cell) of a 128 input. */
	private static double[] anchors() {
		double[] a = new double[896 * 2];
		int i = 0;
		for (int[] layer : new int[][] {{16, 2}, {8, 6}}) {
			for (int y = 0; y < layer[0]; y++) for (int x = 0; x < layer[0]; x++) for (int k = 0; k < layer[1]; k++) {
				a[i++] = (x + 0.5) / layer[0];
				a[i++] = (y + 0.5) / layer[0];
			}
		}
		return a;
	}

	/**
	 * The best face from the detector outputs (896x16 regressors, 896 logits) for an input that was the image padded to a
	 * square of {@code side} pixels with the image at (ox, oy); null when no score reaches 0.5.
	 */
	public static Roi detect(float[] reg, float[] logits, double side, double ox, double oy) {
		int best = 0;
		for (int i = 1; i < logits.length; i++) if (logits[i] > logits[best]) best = i;
		if (logits[best] < 0) return null; // sigmoid(0) = 0.5
		int r = best * 16;
		double ax = ANCHORS[best * 2], ay = ANCHORS[best * 2 + 1];
		double cx = (reg[r] / 128 + ax) * side - ox, cy = (reg[r + 1] / 128 + ay) * side - oy;
		double w = reg[r + 2] / 128 * side, h = reg[r + 3] / 128 * side;
		// keypoint 0 is the person's right eye, 1 the left one
		double x0 = (reg[r + 4] / 128 + ax) * side, y0 = (reg[r + 5] / 128 + ay) * side;
		double x1 = (reg[r + 6] / 128 + ax) * side, y1 = (reg[r + 7] / 128 + ay) * side;
		return new Roi(cx, cy, Math.max(w, h) * 1.5, Math.atan2(y1 - y0, x1 - x0));
	}

	/** The crop for the next frame from this frame's landmarks (x, y, z per landmark), like MediaPipe's tracking. */
	public static Roi fromLandmarks(float[] p) {
		double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
		for (int i = 0; i < LANDMARKS; i++) {
			minX = Math.min(minX, p[i * 3]);
			maxX = Math.max(maxX, p[i * 3]);
			minY = Math.min(minY, p[i * 3 + 1]);
			maxY = Math.max(maxY, p[i * 3 + 1]);
		}
		double rot = Math.atan2(p[263 * 3 + 1] - p[33 * 3 + 1], p[263 * 3] - p[33 * 3]);
		return new Roi((minX + maxX) / 2, (minY + maxY) / 2, Math.max(maxX - minX, maxY - minY) * 1.5, rot);
	}

	/**
	 * Head yaw, pitch and roll (radians) the way BlockTuber's solveFace reads MediaPipe's transformation matrix, but with the
	 * rotation built from the eye corners (33, 263) and forehead to chin (10, 152). Offsets from the real neutral pose are
	 * removed by calibration.
	 */
	public static float[] head(float[] p, boolean mirror) {
		// camera frame: x right, y up, z toward the viewer
		double[] ex = norm(sub(p, 263, 33));
		double[] ey = sub(p, 10, 152);
		double d = dot(ey, ex);
		ey = norm(new double[] {ey[0] - ex[0] * d, ey[1] - ex[1] * d, ey[2] - ex[2] * d});
		double[] ez = {ex[1] * ey[2] - ex[2] * ey[1], ex[2] * ey[0] - ex[0] * ey[2], ex[0] * ey[1] - ex[1] * ey[0]};
		double s = mirror ? -1 : 1;
		// R columns are ex, ey, ez: r02 = ez.x, r10 = ex.y, r11 = ey.y, r12 = ez.y, r22 = ez.z
		return new float[] {(float) Math.atan2(s * ez[0], ez[2]), (float) Math.atan2(-ez[1], Math.hypot(ez[0], ez[2])), (float) Math.atan2(s * ex[1], ey[1])};
	}

	/** The pose model's crop guessed from the face: hips about 3.5 face heights below it, a crop of 11 (a full body at 1.25x). */
	public static Roi bodyFromFace(Roi face) {
		double h = face.size() / 1.5, c = Math.cos(face.rotation()), s = Math.sin(face.rotation());
		return new Roi(face.cx() - s * 3.5 * h, face.cy() + c * 3.5 * h, 11 * h, face.rotation());
	}

	/**
	 * The next crop from the pose model's 39 landmarks (x, y, z, visibility, presence in crop pixels), like MediaPipe's tracking:
	 * centred on the hips (33), twice the hips to scale point (34) distance at 1.25x, upright along them. m is the crop's toImage.
	 */
	public static Roi bodyFromPose(float[] lm, double[] m) {
		double ax = m[0] * lm[33 * 5] + m[1] * lm[33 * 5 + 1] + m[2], ay = m[3] * lm[33 * 5] + m[4] * lm[33 * 5 + 1] + m[5];
		double bx = m[0] * lm[34 * 5] + m[1] * lm[34 * 5 + 1] + m[2], by = m[3] * lm[34 * 5] + m[4] * lm[34 * 5 + 1] + m[5];
		return new Roi(ax, ay, 2 * Math.hypot(bx - ax, by - ay) * 1.25, Math.PI / 2 - Math.atan2(-(by - ay), bx - ax));
	}

	/**
	 * Upper arm angles (armL x, z, armR x, z; 0 for an arm under 0.5 visibility) the way BlockTuber's solvePose reads the world
	 * landmarks (39 x 3, metres), after turning them back by the crop rotation as MediaPipe does.
	 */
	public static float[] arms(float[] lm, float[] world, double rotation, boolean mirror) {
		// landmark 11/13 = person's left shoulder/elbow; mirrored, the person's right arm drives armL
		int[] left = mirror ? new int[] {12, 14} : new int[] {11, 13}, right = mirror ? new int[] {11, 13} : new int[] {12, 14};
		float[] out = new float[4];
		arm(lm, world, rotation, mirror, left, out, 0);
		arm(lm, world, rotation, mirror, right, out, 2);
		return out;
	}

	private static void arm(float[] lm, float[] w, double rot, boolean mirror, int[] j, float[] out, int at) {
		for (int i : j) if (lm[i * 5 + 3] < 0) return; // visibility logit, sigmoid < 0.5
		double c = Math.cos(rot), s = Math.sin(rot);
		double dx = w[j[1] * 3] - w[j[0] * 3], dy = w[j[1] * 3 + 1] - w[j[0] * 3 + 1], dz = w[j[1] * 3 + 2] - w[j[0] * 3 + 2];
		double vx = (mirror ? -1 : 1) * (c * dx - s * dy), vy = -(s * dx + c * dy), vz = -dz;
		if (vx == 0 && vy == 0 && vz == 0) return;
		out[at] = (float) Math.atan2(-vz, -vy);
		out[at + 1] = (float) Math.atan2(vx, Math.hypot(vy, vz));
	}

	private static double[] sub(float[] p, int a, int b) {
		return new double[] {p[a * 3] - p[b * 3], -(p[a * 3 + 1] - p[b * 3 + 1]), -(p[a * 3 + 2] - p[b * 3 + 2])};
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static double[] norm(double[] v) {
		double l = Math.sqrt(dot(v, v));
		return new double[] {v[0] / l, v[1] / l, v[2] / l};
	}
}
