package dev.eyw;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ThreadLocalRandom;
import org.jspecify.annotations.Nullable;

/**
 * Seeds that are known to have a centre from which every advancement is in reach, with that centre.
 *
 * <p>Such a centre exists on roughly one seed in three thousand, far too rare to look for while a world is being
 * created. So they are found ahead of time with {@link SeedScout}, each one checked in a real world, and shipped in
 * eyw/seeds.json. A new world made without typing a seed gets one of these. The list holds for the game version and
 * the default block values it was made with.
 */
public final class VerifiedSeeds {
	private static final Map<Long, int[]> CENTRES = new HashMap<>();
	private static final List<Long> SEEDS = new ArrayList<>();

	static {
		try (InputStream in = VerifiedSeeds.class.getResourceAsStream("/eyw/seeds.json")) {
			if (in != null) {
				try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
					JsonArray seeds = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("seeds");
					for (JsonElement element : seeds) {
						JsonArray entry = element.getAsJsonArray();
						long seed = Long.parseLong(entry.get(0).getAsString());
						CENTRES.put(seed, new int[] {entry.get(1).getAsInt(), entry.get(2).getAsInt()});
						SEEDS.add(seed);
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			EarnYourWorld.LOGGER.error("Could not read eyw/seeds.json; new worlds will use ordinary random seeds", e);
		}
	}

	/** A seed from the list, or empty when the list is off or missing. */
	public static OptionalLong pick() {
		EywConfig config = EywConfig.get();
		if (!config.enabled || !config.verifiedSeeds || SEEDS.isEmpty()) {
			return OptionalLong.empty();
		}
		return OptionalLong.of(SEEDS.get(ThreadLocalRandom.current().nextInt(SEEDS.size())));
	}

	/** The area to start in for a seed on the list as {x, z}, or null for any other seed. */
	public static int @Nullable [] centre(final long seed) {
		return CENTRES.get(seed);
	}

	public static int count() {
		return SEEDS.size();
	}

	private VerifiedSeeds() {
	}
}
