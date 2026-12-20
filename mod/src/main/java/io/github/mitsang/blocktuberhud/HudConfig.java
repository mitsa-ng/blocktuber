package io.github.mitsang.blocktuberhud;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Config values plus their parsing and validation. No Minecraft imports so it can be unit tested. */
public record HudConfig(boolean enabled, String skinFile, Boolean slim, int size, int margin, int facing, boolean tracking, String trackingUrl, boolean camera, double x, double y) {
	public static final int SIZE_MIN = 8, SIZE_MAX = 160, MARGIN_MIN = 0, MARGIN_MAX = 64, FACING_MIN = -180, FACING_MAX = 180;
	public static final String DEFAULT_URL = "ws://127.0.0.1:8765/relay";
	public static final HudConfig DEFAULTS = new HudConfig(true, "", null, 40, 8, 0, true, DEFAULT_URL, false, 1, 1);
	public static final String DEFAULT_JSON = DEFAULTS.toJson();

	public String toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("enabled", enabled);
		o.addProperty("skinFile", skinFile);
		o.add("slim", slim == null ? JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(slim));
		o.addProperty("size", size);
		o.addProperty("margin", margin);
		o.addProperty("facing", facing);
		o.addProperty("tracking", tracking);
		o.addProperty("trackingUrl", trackingUrl);
		o.addProperty("camera", camera);
		o.addProperty("x", x);
		o.addProperty("y", y);
		return new GsonBuilder().setPrettyPrinting().serializeNulls().disableHtmlEscaping().create().toJson(o) + "\n";
	}

	/** How far x and y may push the figure past an edge, in figure widths/heights: a quarter of it always stays on screen. */
	public static final double POS_MIN = -0.75, POS_MAX = 1.75;

	/**
	 * The figure's box (x0, y0, x1, y1) on a GUI of this size. From 0 to 1, x and y place it between the left/top and the
	 * right/bottom edge, keeping the margin; below 0 or above 1 it goes past that edge by that much of its own size (1.5 at
	 * the bottom shows only the upper half).
	 */
	public int[] box(int guiWidth, int guiHeight) {
		int w = size * 3 / 2, h = size * 7 / 3;
		int x0 = start(x, guiWidth, w), y0 = start(y, guiHeight, h);
		return new int[] {x0, y0, x0 + w, y0 + h};
	}

	private int start(double f, int guiLength, int boxLength) {
		int room = Math.max(0, guiLength - 2 * margin - boxLength);
		double past = f < 0 ? f : f > 1 ? f - 1 : 0;
		return margin + (int) Math.round(Math.max(0, Math.min(1, f)) * room + past * boxLength);
	}

	/** The x or y that puts the box's left/top edge at pos (the inverse of {@link #box}), clamped to POS_MIN..POS_MAX. */
	public double fraction(int pos, int guiLength, int boxLength) {
		int room = Math.max(0, guiLength - 2 * margin - boxLength), d = pos - margin;
		double f = d < 0 ? (double) d / boxLength : d > room ? 1 + (double) (d - room) / boxLength : (double) d / room;
		return Math.max(POS_MIN, Math.min(POS_MAX, f));
	}

	/** Why the URL may not be used, or null when it is a ws:// URL on a loopback literal. */
	public static String urlError(String url) {
		URI u;
		try {
			u = new URI(url);
		} catch (URISyntaxException e) {
			return "not a valid URL";
		}
		String host = u.getHost();
		if (!"ws".equals(u.getScheme())) return "scheme must be ws";
		if (u.getRawUserInfo() != null) return "user info is not allowed";
		if (host == null || !(host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("[::1]"))) {
			return "host must be 127.0.0.1, localhost or [::1]";
		}
		if (u.getPort() == 0 || u.getPort() > 65535) return "port out of range";
		return null;
	}

	/** Parsed config and the problems found while reading it. */
	public record Result(HudConfig config, List<String> warnings) {}

	public static Result parse(String json) {
		List<String> warnings = new ArrayList<>();
		JsonObject o;
		try {
			o = JsonParser.parseString(json).getAsJsonObject();
		} catch (RuntimeException e) {
			warnings.add("config is not a valid JSON object, using defaults (" + e.getMessage() + ")");
			return new Result(DEFAULTS, warnings);
		}
		boolean enabled = DEFAULTS.enabled;
		JsonElement e = o.get("enabled");
		if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) enabled = e.getAsBoolean();
		else if (e != null) warnings.add("enabled must be true or false, using " + enabled);

		String skinFile = DEFAULTS.skinFile;
		e = o.get("skinFile");
		if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) skinFile = e.getAsString().trim();
		else if (e != null && !e.isJsonNull()) warnings.add("skinFile must be a string, using none");

		Boolean slim = null;
		e = o.get("slim");
		if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) slim = e.getAsBoolean();
		else if (e != null && !e.isJsonNull()) warnings.add("slim must be true, false or null, using null");

		boolean tracking = DEFAULTS.tracking;
		e = o.get("tracking");
		if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) tracking = e.getAsBoolean();
		else if (e != null) warnings.add("tracking must be true or false, using " + tracking);

		String url = DEFAULTS.trackingUrl;
		e = o.get("trackingUrl");
		if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) url = e.getAsString().trim();
		else if (e != null) warnings.add("trackingUrl must be a string, using " + url);
		String urlError = urlError(url);
		if (urlError != null && tracking) {
			warnings.add("trackingUrl rejected (" + urlError + "), tracking stays off");
			tracking = false;
		}

		boolean camera = DEFAULTS.camera;
		e = o.get("camera");
		if (e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean()) camera = e.getAsBoolean();
		else if (e != null) warnings.add("camera must be true or false, using " + camera);

		double x = fraction(o, "x", warnings), y = fraction(o, "y", warnings);

		return new Result(new HudConfig(enabled, skinFile, slim,
			number(o, "size", DEFAULTS.size, SIZE_MIN, SIZE_MAX, warnings),
			number(o, "margin", DEFAULTS.margin, MARGIN_MIN, MARGIN_MAX, warnings),
			number(o, "facing", DEFAULTS.facing, FACING_MIN, FACING_MAX, warnings), tracking, url, camera, x, y), warnings);
	}

	private static double fraction(JsonObject o, String key, List<String> warnings) {
		JsonElement e = o.get(key);
		if (e == null) return 1;
		if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber() || !Double.isFinite(e.getAsDouble())) {
			warnings.add(key + " must be a number, using 1");
			return 1;
		}
		double v = e.getAsDouble(), c = Math.max(POS_MIN, Math.min(POS_MAX, v));
		if (c != v) warnings.add(key + " clamped to " + c + " (allowed " + POS_MIN + " to " + POS_MAX + ")");
		return c;
	}

	private static int number(JsonObject o, String key, int def, int min, int max, List<String> warnings) {
		JsonElement e = o.get(key);
		if (e == null) return def;
		if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
			warnings.add(key + " must be a number, using " + def);
			return def;
		}
		long v = Math.round(e.getAsDouble());
		int c = (int) Math.max(min, Math.min(max, v));
		if (c != v) warnings.add(key + " clamped to " + c + " (allowed " + min + " to " + max + ")");
		return c;
	}

	/** Reads the file, creating it with defaults if missing. A broken file is left untouched. */
	public static Result load(Path file) {
		try {
			if (!Files.exists(file)) {
				Files.createDirectories(file.getParent());
				Files.writeString(file, DEFAULT_JSON);
				return new Result(DEFAULTS, List.of());
			}
			return parse(Files.readString(file));
		} catch (IOException e) {
			return new Result(DEFAULTS, List.of("cannot read " + file + ": " + e.getMessage()));
		}
	}
}
