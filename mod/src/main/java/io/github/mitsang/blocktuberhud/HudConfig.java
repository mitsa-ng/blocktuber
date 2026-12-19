package io.github.mitsang.blocktuberhud;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Config values plus their parsing and validation. No Minecraft imports so it can be unit tested. */
public record HudConfig(boolean enabled, String skinFile, Boolean slim, int size, int margin) {
	public static final HudConfig DEFAULTS = new HudConfig(true, "", null, 40, 8);
	public static final String DEFAULT_JSON = """
		{
		  "enabled": true,
		  "skinFile": "",
		  "slim": null,
		  "size": 40,
		  "margin": 8
		}
		""";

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

		return new Result(new HudConfig(enabled, skinFile, slim,
			number(o, "size", DEFAULTS.size, 8, 160, warnings),
			number(o, "margin", DEFAULTS.margin, 0, 64, warnings)), warnings);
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
