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
}
