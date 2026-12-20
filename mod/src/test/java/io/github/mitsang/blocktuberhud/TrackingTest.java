package io.github.mitsang.blocktuberhud;

import static org.junit.jupiter.api.Assertions.*;

import io.github.mitsang.blocktuberhud.TrackingMessage.FaceConfig;
import io.github.mitsang.blocktuberhud.TrackingMessage.Look;
import io.github.mitsang.blocktuberhud.TrackingMessage.Rig;
import org.junit.jupiter.api.Test;

class TrackingTest {
	private static final String RIG = """
		{"type":"rig","rig":{"head":{"yaw":0.6,"pitch":0.5,"roll":-0.2},"body":{"yaw":0.1,"roll":0.2},
		"armL":{"x":-1.2,"z":1.57},"armR":{"x":0.3,"z":-1.0},"legL":{"x":-1.3},"legR":{"x":0.4},"blinkL":1,"blinkR":0.5,"mouth":0.9}}""";

	@Test void configRoundTrip() {
		HudConfig c = new HudConfig(false, "skins/a b.png", true, 99, 3, -45, 0.25, 0, HudConfig.Source.CAMERA, "ws://localhost:9000/x", false, true, false, true);
		HudConfig.Result r = HudConfig.parse(c.toJson());
		assertEquals(c, r.config());
		assertTrue(r.warnings().isEmpty());
		HudConfig d = new HudConfig(true, "", null, 8, 64, 180, 1, 0.5, HudConfig.Source.OFF, "ws://[::1]:1/relay", true, false, true, false);
		assertEquals(d, HudConfig.parse(d.toJson()).config());
		assertTrue(HudConfig.DEFAULTS.toJson().contains("\"slim\": null"));
	}

	@Test void urlValidation() {
		for (String ok : new String[] {"ws://127.0.0.1:8765/relay", "ws://localhost/relay", "ws://LOCALHOST:1", "ws://[::1]:8765/relay", "ws://127.0.0.1"}) {
			assertNull(HudConfig.urlError(ok), ok);
		}
		for (String bad : new String[] {"wss://127.0.0.1:8765/relay", "http://127.0.0.1:8765/", "ws://example.com/relay", "ws://127.0.0.2:8765/",
			"ws://127.0.0.1.evil.com/relay", "ws://127.0.0.1@evil.com/relay", "ws://user@127.0.0.1/relay", "ws://0.0.0.0:8765/", "ws://[::]:8765/",
			"ws://192.168.1.5/", "ws://localhost.evil.com/", "ws://127.0.0.1:0/", "ws://127.0.0.1:99999/", "ws://", "", "not a url", "127.0.0.1:8765", "ws://127.0.0.1:8765:1/"}) {
			assertNotNull(HudConfig.urlError(bad), bad);
		}
	}

	@Test void badUrlKeepsTrackingOff() {
		HudConfig.Result r = HudConfig.parse("{\"tracking\":true,\"trackingUrl\":\"ws://example.com/relay\"}");
		assertEquals(HudConfig.Source.OFF, r.config().source());
		assertEquals(1, r.warnings().size());
		assertEquals(HudConfig.Source.APP, HudConfig.parse("{}").config().source());
	}

	@Test void oldSwitchesBecomeTheSource() {
		assertEquals(HudConfig.Source.CAMERA, HudConfig.parse("{\"tracking\":true,\"camera\":true}").config().source());
		assertEquals(HudConfig.Source.APP, HudConfig.parse("{\"tracking\":true,\"camera\":false}").config().source());
		assertEquals(HudConfig.Source.OFF, HudConfig.parse("{\"tracking\":false}").config().source());
		assertEquals(HudConfig.Source.OFF, HudConfig.parse("{\"source\":\"off\",\"camera\":true}").config().source());
		HudConfig.Result bad = HudConfig.parse("{\"source\":\"phone\",\"eyes\":\"no\"}");
		assertEquals(HudConfig.Source.APP, bad.config().source());
		assertTrue(bad.config().eyes());
		assertEquals(2, bad.warnings().size());
	}

	@Test void shapeAppliesCalibrationAndSwitches() {
		Rig r = (Rig) TrackingMessage.parse(RIG);
		float[] neutral = {0.1f, 0.2f, -0.1f};
		Rig all = HudConfig.DEFAULTS.shape(r, neutral);
		assertEquals(0.5f, all.headYaw(), 1e-6);
		assertEquals(0.3f, all.headPitch(), 1e-6);
		assertEquals(-0.1f, all.headRoll(), 1e-6);
		assertEquals(r.armLZ(), all.armLZ());
		Rig none = HudConfig.DEFAULTS.withParts(false, false, false, false).shape(r, neutral);
		assertEquals(new Rig(0, 0, 0, r.bodyYaw(), r.bodyRoll(), 0, 0, 0, 0, r.legLX(), r.legRX(), 0, 0, 0), none);
	}

	@Test void parsesRig() {
		Rig r = (Rig) TrackingMessage.parse(RIG);
		assertEquals(0.6f, r.headYaw());
		assertEquals(0.5f, r.headPitch());
		assertEquals(-1.2f, r.armLX());
		assertEquals(1.57f, r.armLZ());
		assertEquals(-1.0f, r.armRZ());
		assertEquals(-1.3f, r.legLX());
		assertEquals(0.9f, r.mouth());
	}

	@Test void clampsAndRejects() {
		Rig r = (Rig) TrackingMessage.parse("{\"type\":\"rig\",\"rig\":{\"head\":{\"yaw\":50,\"pitch\":-50},\"body\":{},\"armL\":{},\"armR\":{},\"legL\":{},\"legR\":{},\"blinkL\":7,\"blinkR\":-3}}");
		assertEquals((float) Math.PI, r.headYaw());
		assertEquals((float) -Math.PI, r.headPitch());
		assertEquals(1f, r.blinkL());
		assertEquals(0f, r.blinkR());
		assertEquals(0f, r.headRoll());
		assertNull(TrackingMessage.parse("{\"type\":\"rig\",\"rig\":{\"head\":{\"yaw\":1e999},\"body\":{},\"armL\":{},\"armR\":{},\"legL\":{},\"legR\":{}}}"));
		assertNull(TrackingMessage.parse("{\"type\":\"rig\",\"rig\":{\"head\":{\"yaw\":\"1\"},\"body\":{},\"armL\":{},\"armR\":{},\"legL\":{},\"legR\":{}}}"));
		assertNull(TrackingMessage.parse("{\"type\":\"rig\",\"rig\":{\"head\":1,\"body\":{},\"armL\":{},\"armR\":{},\"legL\":{},\"legR\":{}}}"));
		assertNull(TrackingMessage.parse("{\"type\":\"rig\"}"));
	}

	@Test void ignoresJunk() {
		for (String s : new String[] {"", "{ nope", "[]", "null", "42", "{\"type\":\"skin\",\"data\":\"AAAA\"}", "{\"type\":\"cape\",\"data\":null}",
			"{\"type\":7}", "{\"nottype\":1}", RIG + "x", "{\"type\":\"rig\",\"rig\":{}} trailing"}) {
			assertNull(TrackingMessage.parse(s), s);
		}
	}

	@Test void parsesFaces() {
		assertNull(((Look) TrackingMessage.parse("{\"type\":\"look\",\"sticky\":true,\"faces\":null,\"nametag\":{},\"camera\":{}}")).faces());
		Look l = (Look) TrackingMessage.parse("{\"type\":\"look\",\"faces\":{\"eyeL\":[1,2],\"eyeR\":[],\"mouth\":[63],\"lidColor\":[1,2,3],\"mouthColor\":[255,0,9]}}");
		assertArrayEquals(new int[] {1, 2}, l.faces().eyeL());
		assertEquals(0, l.faces().eyeR().length);
		assertArrayEquals(new int[] {1, 2, 3}, l.faces().lidColor());
		Look nolid = (Look) TrackingMessage.parse("{\"type\":\"look\",\"faces\":{\"eyeL\":[1],\"eyeR\":[2],\"mouth\":[3],\"lidColor\":null,\"mouthColor\":[0,0,0]}}");
		assertNull(nolid.faces().lidColor());
	}

	@Test void rejectsBadFaces() {
		String[] bad = {"\"eyeL\":[64]", "\"eyeL\":[-1]", "\"eyeL\":[1.5]", "\"eyeL\":[\"1\"]", "\"eyeL\":5", "\"mouthColor\":[1,2]", "\"mouthColor\":[1,2,256]",
			"\"lidColor\":[1,2,3,4]", "\"mouth\":[" + "1,".repeat(64) + "1]", "\"eyeR\":[null]"};
		for (String b : bad) assertNull(TrackingMessage.parse("{\"type\":\"look\",\"faces\":{" + b + "}}"), b);
		assertNull(TrackingMessage.parse("{\"type\":\"look\",\"faces\":[]}"));
		assertNotNull(TrackingMessage.parse("{\"type\":\"look\",\"faces\":{\"mouth\":[" + "1,".repeat(63) + "1]}}"));
	}

	@Test void hysteresis() {
		FacePatch.Expression e = new FacePatch.Expression();
		Rig r = (Rig) TrackingMessage.parse(RIG);
		assertEquals(FacePatch.L | FacePatch.M, e.update(r)); // blinkL 1, blinkR 0.5 is not above 0.6, mouth 0.9
		assertEquals(FacePatch.L | FacePatch.M, e.update(rig(0.5f, 0.5f, 0.5f))); // stays on above 0.4
		assertEquals(0, e.update(rig(0.39f, 0.4f, 0.1f)) & FacePatch.L);
		assertEquals(0, e.update(rig(0.5f, 0.6f, 0.5f)) & ~FacePatch.M & FacePatch.R); // 0.6 is not above 0.6
		assertEquals(FacePatch.R, e.update(rig(0.5f, 0.61f, 0f)) & FacePatch.R);
		e.reset();
		assertEquals(0, e.update(rig(0.5f, 0.5f, 0.5f)));
	}

	private static Rig rig(float l, float r, float m) {
		return new Rig(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, l, r, m);
	}

	private static int[] skin() {
		int[] s = new int[64 * 64];
		for (int i = 0; i < s.length; i++) s[i] = 0xFF000000 | i; // every pixel distinct
		return s;
	}

	@Test void patchUsesPixelAboveOrLidColor() {
		int[] s = skin();
		int[] p = FacePatch.patch(s, FaceConfig.DEFAULT, FacePatch.L);
		// eyeL index 37 = x5,y4 -> skin (13,12); the pixel above is (13,11)
		assertEquals(s[11 * 64 + 13], p[12 * 64 + 13]);
		assertEquals(s[11 * 64 + 14], p[12 * 64 + 14]);
		assertEquals(s[12 * 64 + 9], p[12 * 64 + 9]); // right eye untouched
		assertEquals(s[13 * 64 + 12], p[13 * 64 + 12]); // mouth untouched
		assertNotSame(s, p);
		FaceConfig lid = new FaceConfig(new int[] {0, 8}, new int[] {7}, new int[] {63}, new int[] {10, 20, 30}, new int[] {1, 2, 3});
		int[] q = FacePatch.patch(s, lid, FacePatch.L | FacePatch.R | FacePatch.M);
		assertEquals(0xFF0A141E, q[8 * 64 + 8]);
		assertEquals(0xFF0A141E, q[9 * 64 + 8]);
		assertEquals(0xFF0A141E, q[8 * 64 + 15]);
		assertEquals(0xFF010203, q[15 * 64 + 15]);
		// without a lid colour the top row samples itself, so it stays unchanged
		FaceConfig top = new FaceConfig(new int[] {0}, new int[0], new int[0], null, new int[] {0, 0, 0});
		assertEquals(s[8 * 64 + 8], FacePatch.patch(s, top, FacePatch.L)[8 * 64 + 8]);
		assertArrayEquals(s, FacePatch.patch(s, FaceConfig.DEFAULT, 0));
	}

	/** Face rows top to bottom; base layer first, then the hat layer ('.' is transparent). H hair, S skin, s shaded skin, B fringe shadow, D d e eye shades, W eye white, M mouth. */
	private static int[] face(String base, String hat) {
		java.util.Map<Character, Integer> c = java.util.Map.of('H', 0xFFFFFFFF, 'S', 0xFFFFEDDB, 's', 0xFFFFD9CF, 'B', 0xFFE2AFBA,
			'D', 0xFF4F6466, 'd', 0xFF6A9194, 'e', 0xFFB0E8D7, 'W', 0xFFF8F8F8, 'M', 0xFFFA9AB0, '.', 0);
		int[] s = new int[64 * 64];
		for (int i = 0; i < 64; i++) {
			s[(8 + i / 8) * 64 + 8 + i % 8] = c.get(base.charAt(i));
			s[(8 + i / 8) * 64 + 40 + i % 8] = c.get(hat.charAt(i));
		}
		return s;
	}

	@Test void detectsTallEyesAndLowMouth() {
		// eyes three rows high next to hair that covers the outer column, a hair lock between them, mouth in the last row
		FaceConfig f = FacePatch.detect(face(
			"HHHHHHHH" + "HHHHHHHH" + "HBBBBBBH" + "BssssssB" + "DDsSSsDD" + "sdSSSSds" + "seSSSSes" + "sSSMMSSs",
			"HHHHHHHH" + "HHHHHHHH" + "HHHHHHHH" + "HH.HH.HH" + "H..HH..H" + "H..H...H" + "H......H" + "H......H"));
		assertArrayEquals(new int[] {32, 33, 41, 49}, f.eyeR()); // 32 is under the hair but shows at its edge
		assertArrayEquals(new int[] {38, 39, 46, 54}, f.eyeL());
		assertArrayEquals(new int[] {59, 60}, f.mouth());
		assertArrayEquals(new int[] {0xFF, 0xED, 0xDB}, f.lidColor());
	}

	@Test void detectsClassicFaceAndFallsBack() {
		// brown hair, eyes of a white and a dark pixel in row 4, a nose in row 5, mouth in row 6
		String none = ".".repeat(64);
		FaceConfig f = FacePatch.detect(face(
			"DDDDDDDD" + "DDDDDDDD" + "DSSSSSSD" + "SSSSSSSS" + "SWdSSdWS" + "SSSssSSS" + "SSMMMMSS" + "SSSSSSSS", none));
		assertArrayEquals(new int[] {33, 34}, f.eyeR());
		assertArrayEquals(new int[] {37, 38}, f.eyeL());
		assertArrayEquals(new int[] {50, 51, 52, 53}, f.mouth());
		// nothing to find: one flat colour
		FaceConfig flat = FacePatch.detect(face("S".repeat(64), none));
		assertArrayEquals(FaceConfig.DEFAULT.eyeL(), flat.eyeL());
		assertArrayEquals(FaceConfig.DEFAULT.mouth(), flat.mouth());
		assertNull(flat.lidColor());
	}

	@Test void mouthIsDrawnOverEyes() {
		FaceConfig c = new FaceConfig(new int[] {5}, new int[0], new int[] {5}, new int[] {9, 9, 9}, new int[] {1, 2, 3});
		assertEquals(0xFF010203, FacePatch.patch(skin(), c, FacePatch.L | FacePatch.M)[8 * 64 + 13]);
	}

	@Test void angleConversion() {
		ModelPose p = ModelPose.of((Rig) TrackingMessage.parse(RIG));
		assertEquals(0.5f, p.headX()); // pitch > 0 looks down in both
		assertEquals(-1.2f, p.armLX()); // x < 0 swings forward in both
		assertEquals(-1.57f, p.armLZ()); // left arm raised outward is negative zRot in Minecraft
		assertEquals(1.0f, p.armRZ()); // right arm raised outward is positive zRot in Minecraft
		assertEquals(-1.3f, p.legLX());
		assertEquals(0.4f, p.legRX());
		assertEquals(ModelPose.HEAD_YAW_SIGN * 0.6f, p.headY());
		assertEquals(ModelPose.HEAD_ROLL_SIGN * -0.2f, p.headZ());
	}
}
