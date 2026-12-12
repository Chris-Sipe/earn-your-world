package dev.eyw;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The poem's words, for the server. They live in the language file so there is one place to edit them; the client
 * reads them as translations, and the server reads the same file to write the lectern's book, which is all a player
 * without the mod ever sees.
 */
public final class PoemText {
	private static JsonObject lang;

	/** Lines of one part ("opening", "kept", "opened", "again"), in order. An empty string is a blank line. */
	public static List<String> lines(final String part) {
		List<String> lines = new ArrayList<>();
		for (int n = 1; lang().has(key(part, n)); n++) {
			lines.add(lang().get(key(part, n)).getAsString());
		}
		return lines;
	}

	/** How many lines a part has, so the client can ask for each by key. */
	public static String key(final String part, final int n) {
		return "eyw.poem." + part + "." + n;
	}

	public static String keepLine() {
		return text("eyw.poem.choice.keep");
	}

	public static String openLine() {
		return text("eyw.poem.choice.open");
	}

	public static String text(final String key) {
		return lang().has(key) ? lang().get(key).getAsString() : key;
	}

	private static JsonObject lang() {
		if (lang == null) {
			try (InputStream in = PoemText.class.getResourceAsStream("/assets/eyw/lang/en_us.json")) {
				lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			} catch (Exception e) {
				EarnYourWorld.LOGGER.error("Could not read the poem", e);
				lang = new JsonObject();
			}
		}
		return lang;
	}

	private PoemText() {
	}
}
