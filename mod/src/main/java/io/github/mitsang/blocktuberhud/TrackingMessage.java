package io.github.mitsang.blocktuberhud;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;

/** Parses and validates relay messages from BlockTuber. Angles are three.js radians as sent; see {@link ModelPose} for Minecraft's. */
public final class TrackingMessage {
	public static final int MAX_BYTES = 1 << 20;

	public sealed interface Message permits Rig, Look {}

	public record Rig(float headYaw, float headPitch, float headRoll, float bodyYaw, float bodyRoll,
			float armLX, float armLZ, float armRX, float armRZ, float legLX, float legRX,
			float blinkL, float blinkR, float mouth) implements Message {}

	/** Face pixel indices (0..63 in the 8x8 head front) and colours; lidColor may be null. */
	public record FaceConfig(int[] eyeL, int[] eyeR, int[] mouth, int[] lidColor, int[] mouthColor) {
		public static final FaceConfig DEFAULT = new FaceConfig(new int[] {37, 38}, new int[] {33, 34}, new int[] {51, 52}, null, new int[] {90, 40, 40});
	}

	/** faces is null when the app has no custom face pixels; the receiver then picks them for its own skin. */
	public record Look(FaceConfig faces) implements Message {}

	private static final class Bad extends RuntimeException {
		Bad() { super(null, null, false, false); }
	}

	/** Returns the message, or null for anything malformed, invalid or of an unknown type. */
	public static Message parse(String text) {
		try {
			JsonReader reader = new JsonReader(new StringReader(text));
			reader.setStrictness(Strictness.STRICT);
			JsonElement root = JsonParser.parseReader(reader);
			if (!root.isJsonObject() || reader.peek() != JsonToken.END_DOCUMENT) return null;
			JsonObject o = root.getAsJsonObject();
			String type = o.has("type") && o.get("type").isJsonPrimitive() ? o.get("type").getAsString() : "";
			return switch (type) {
				case "rig" -> rig(o.get("rig"));
				case "look" -> o.get("faces") == null || o.get("faces").isJsonNull() ? new Look(null) : new Look(faces(o.get("faces")));
				default -> null;
			};
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	private static Rig rig(JsonElement e) {
		JsonObject r = obj(e);
		JsonObject head = obj(r.get("head")), body = obj(r.get("body"));
		JsonObject armL = obj(r.get("armL")), armR = obj(r.get("armR")), legL = obj(r.get("legL")), legR = obj(r.get("legR"));
		float pi = (float) Math.PI;
		return new Rig(num(head, "yaw", pi), num(head, "pitch", pi), num(head, "roll", pi), num(body, "yaw", pi), num(body, "roll", pi),
			num(armL, "x", pi), num(armL, "z", pi), num(armR, "x", pi), num(armR, "z", pi), num(legL, "x", pi), num(legR, "x", pi),
			num(r, "blinkL", 1), num(r, "blinkR", 1), num(r, "mouth", 1));
	}

	private static JsonObject obj(JsonElement e) {
		if (e == null || !e.isJsonObject()) throw new Bad();
		return e.getAsJsonObject();
	}

	/** Missing is 0 like the app; a wrong type or non finite value rejects the message. Angles clamp to +-limit, 0..1 values to 0..1. */
	private static float num(JsonObject o, String key, float limit) {
		JsonElement e = o.get(key);
		if (e == null) return 0;
		if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new Bad();
		double v = e.getAsDouble();
		if (!Double.isFinite(v)) throw new Bad();
		return (float) (limit == 1 ? Math.max(0, Math.min(1, v)) : Math.max(-limit, Math.min(limit, v)));
	}

	private static FaceConfig faces(JsonElement e) {
		JsonObject f = obj(e);
		FaceConfig d = FaceConfig.DEFAULT;
		JsonElement lid = f.get("lidColor");
		return new FaceConfig(indices(f.get("eyeL"), d.eyeL()), indices(f.get("eyeR"), d.eyeR()), indices(f.get("mouth"), d.mouth()),
			lid == null || lid.isJsonNull() ? null : rgb(lid), f.get("mouthColor") == null ? d.mouthColor() : rgb(f.get("mouthColor")));
	}

	private static int[] indices(JsonElement e, int[] def) {
		if (e == null) return def;
		return ints(e, 0, 63, 64);
	}

	private static int[] rgb(JsonElement e) {
		int[] c = ints(e, 0, 255, 3);
		if (c.length != 3) throw new Bad();
		return c;
	}

	private static int[] ints(JsonElement e, int min, int max, int maxLen) {
		if (!e.isJsonArray()) throw new Bad();
		JsonArray a = e.getAsJsonArray();
		if (a.size() > maxLen) throw new Bad();
		int[] out = new int[a.size()];
		for (int i = 0; i < out.length; i++) {
			JsonElement n = a.get(i);
			if (!n.isJsonPrimitive() || !n.getAsJsonPrimitive().isNumber()) throw new Bad();
			double v = n.getAsDouble();
			if (v != Math.rint(v) || v < min || v > max) throw new Bad();
			out[i] = (int) v;
		}
		return out;
	}
}
