package io.github.mitsang.blocktuberhud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class FaceMathTest {
	/** Eye corners, forehead and chin of a face looking at the camera, turned in the image plane by roll (radians). */
	private static float[] face(double roll) {
		float[] p = new float[FaceMath.LANDMARKS * 3];
		double[][] pts = {{33, -1, 0}, {263, 1, 0}, {10, 0, -1.2}, {152, 0, 1.2}};
		for (double[] q : pts) {
			int i = (int) q[0];
			p[i * 3] = (float) (100 + 50 * (q[1] * Math.cos(roll) - q[2] * Math.sin(roll)));
			p[i * 3 + 1] = (float) (100 + 50 * (q[1] * Math.sin(roll) + q[2] * Math.cos(roll)));
		}
		return p;
	}

	@Test void headAngles() {
		float[] h = FaceMath.head(face(0), true);
		for (float a : h) assertEquals(0, a, 1e-6);
		float[] r = FaceMath.head(face(Math.toRadians(30)), false), m = FaceMath.head(face(Math.toRadians(30)), true);
		assertEquals(0, r[0], 1e-6);
		assertEquals(0, r[1], 1e-6);
		assertEquals(30, Math.abs(Math.toDegrees(r[2])), 1e-3);
		assertEquals(-r[2], m[2], 1e-6); // mirroring flips roll
	}

	@Test void detectDecodesTheBestAnchor() {
		float[] reg = new float[896 * 16], logits = new float[896];
		java.util.Arrays.fill(logits, -5);
		assertNull(FaceMath.detect(reg, logits, 640, 0, 80));
		// anchor 0 is the first cell of the stride 8 grid, centre (1/32, 1/32); a 64 x 32 box (of 128) with level eyes
		logits[0] = 3;
		reg[2] = 64;
		reg[3] = 32;
		reg[6] = 10;
		FaceMath.Roi r = FaceMath.detect(reg, logits, 640, 0, 80);
		assertEquals(20, r.cx(), 1e-3);
		assertEquals(20 - 80, r.cy(), 1e-3);
		assertEquals(640 * 0.5 * 1.5, r.size(), 1e-3);
		assertEquals(0, r.rotation(), 1e-6);
		// the crop's centre pixel maps to the roi centre
		double[] m = r.toImage(256);
		assertEquals(r.cx(), m[0] * 128 + m[1] * 128 + m[2], 1e-6);
		assertEquals(r.cy(), m[3] * 128 + m[4] * 128 + m[5], 1e-6);
	}
}
