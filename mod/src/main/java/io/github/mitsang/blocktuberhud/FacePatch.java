package io.github.mitsang.blocktuberhud;

import io.github.mitsang.blocktuberhud.TrackingMessage.FaceConfig;
import io.github.mitsang.blocktuberhud.TrackingMessage.Rig;

/** Eyelid and mouth pixels on the 8x8 head front (skin x 8..15, y 8..15), ported from BlockTuber's src/faces.js. */
public final class FacePatch {
	public static final int L = 1, R = 2, M = 4;

	/** Turns the 0..1 blink and mouth values into on/off with hysteresis: on above 0.6, off below 0.4. */
	public static final class Expression {
		private int bits;

		public int update(Rig r) {
			bits = step(bits, L, r.blinkL()) | step(bits, R, r.blinkR()) | step(bits, M, r.mouth());
			return bits;
		}

		public void reset() { bits = 0; }

		private static int step(int bits, int bit, float v) {
			return (bits & bit) != 0 ? (v >= 0.4f ? bit : 0) : (v > 0.6f ? bit : 0);
		}
	}

	/** Copy of a 64x64 ARGB skin with the face pixels for the given L/R/M bits painted. */
	public static int[] patch(int[] skin, FaceConfig cfg, int bits) {
		int[] out = skin.clone();
		if ((bits & L) != 0) for (int i : cfg.eyeL()) out[at(i)] = lid(skin, cfg, i);
		if ((bits & R) != 0) for (int i : cfg.eyeR()) out[at(i)] = lid(skin, cfg, i);
		if ((bits & M) != 0) for (int i : cfg.mouth()) out[at(i)] = rgb(cfg.mouthColor());
		return out;
	}

	private static int at(int i) { return (8 + (i >> 3)) * 64 + 8 + (i & 7); }

	// a closed eye is the lid colour, or the skin pixel directly above inside the face (the row itself for the top row)
	private static int lid(int[] skin, FaceConfig cfg, int i) {
		if (cfg.lidColor() != null) return rgb(cfg.lidColor());
		return 0xFF000000 | skin[(8 + Math.max((i >> 3) - 1, 0)) * 64 + 8 + (i & 7)];
	}

	private static int rgb(int[] c) { return 0xFF000000 | c[0] << 16 | c[1] << 8 | c[2]; }

	/**
	 * Guesses the eye and mouth pixels of a 64x64 ARGB skin, for when BlockTuber sends none. Eyes: pixels that are neither skin tone nor hair
	 * colour, mirrored left and right with something else between them, around row 4. A closed eye is the skin tone. What is not found keeps the default.
	 */
	public static FaceConfig detect(int[] skin) {
		int[] v = new int[64]; // what is seen from the front: the hat layer where it is opaque, else the base layer
		boolean[] base = new boolean[64];
		for (int i = 0; i < 64; i++) {
			int hat = skin[at(i) + 32];
			base[i] = hat >>> 24 < 128;
			v[i] = (base[i] ? skin[at(i)] : hat) & 0xFFFFFF;
		}
		// hair: whatever the hat layer covers, and the colours of the top row
		boolean[] hair = new boolean[64];
		int notHair = 0;
		for (int i = 0; i < 64; i++) {
			hair[i] = !base[i];
			for (int x = 0; x < 8; x++) hair[i] |= far(v[i], v[x]) <= 12;
			if (i >= 24 && (i & 7) % 7 != 0 && !hair[i]) notHair++;
		}
		if (notHair < 10) for (int i = 0; i < 64; i++) hair[i] = !base[i]; // bald: the top row is skin, not hair
		int tone = 0, best = 0;
		for (int i = 24; i < 64; i++) {
			if (hair[i]) continue;
			int n = 0;
			for (int j = 24; j < 64; j++) if (!hair[j] && v[j] == v[i]) n++;
			if (n > best) { best = n; tone = v[i]; }
		}
		boolean[] feature = new boolean[64];
		for (int i = 0; i < 64; i++) feature[i] = !hair[i] && far(v[i], tone) > 48;
		// the white of an eye is close to a pale skin tone: a grey or white pixel beside a feature belongs to it
		boolean[] strong = feature.clone();
		for (int i = 0; i < 64; i++) {
			boolean beside = ((i & 7) > 0 && strong[i - 1]) || ((i & 7) < 7 && strong[i + 1]);
			if (beside && !hair[i] && v[i] != tone && far(v[i], (v[i] & 255) * 0x010101) <= 16) feature[i] = true;
		}

		// left half of a mirrored pair, in a row whose middle is not part of it (that would be a fringe, glasses or a nose)
		boolean[] pair = new boolean[64];
		for (int y = 2; y <= 6; y++) for (int x = 0; x < 3; x++) {
			int i = y * 8 + x;
			pair[i] = feature[i] && feature[y * 8 + 7 - x] && !feature[y * 8 + 3] && !feature[y * 8 + 4];
		}
		boolean[] eye = new boolean[64];
		for (int y : new int[] {4, 3, 5, 2, 6}) {
			for (int x = 0; x < 3; x++) grow(pair, eye, y * 8 + x);
			if (contains(eye)) break;
		}
		FaceConfig d = FaceConfig.DEFAULT;
		int[] eyeR = d.eyeR(), eyeL = d.eyeL(), lid = null;
		if (contains(eye)) {
			// the hat layer is drawn slightly larger, so an eye pixel under its edge still shows a sliver: take those too
			for (int i = 0; i < 64; i++) eye[i] |= (i & 7) == 0 && !base[i] && eye[i + 1] && far(skin[at(i)], skin[at(i + 1)]) <= 12;
			eyeR = java.util.stream.IntStream.range(0, 64).filter(i -> eye[i]).toArray();
			eyeL = java.util.stream.IntStream.range(0, 64).filter(i -> eye[(i & ~7) + 7 - (i & 7)]).toArray();
			lid = new int[] {tone >> 16, tone >> 8 & 255, tone & 255};
		}
		int[] mouth = d.mouth();
		for (int y : new int[] {7, 6}) {
			int[] run = java.util.stream.IntStream.rangeClosed(2, 5).map(x -> y * 8 + x).filter(i -> feature[i]).toArray();
			if (feature[y * 8 + 3] || feature[y * 8 + 4]) if (run.length > 0) mouth = run;
		}
		return new FaceConfig(eyeL, eyeR, mouth, lid, d.mouthColor());
	}

	private static void grow(boolean[] allowed, boolean[] out, int i) {
		if (!allowed[i] || out[i]) return;
		out[i] = true;
		if (i >= 8) grow(allowed, out, i - 8);
		if (i < 56) grow(allowed, out, i + 8);
		if ((i & 7) > 0) grow(allowed, out, i - 1);
		if ((i & 7) < 7) grow(allowed, out, i + 1);
	}

	private static boolean contains(boolean[] a) {
		for (boolean b : a) if (b) return true;
		return false;
	}

	/** Largest difference of one colour channel. */
	private static int far(int a, int b) {
		return Math.max(Math.abs((a >> 16 & 255) - (b >> 16 & 255)), Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a & 255) - (b & 255))));
	}
}
