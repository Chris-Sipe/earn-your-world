package dev.eyw;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Settings read from config/eyw.json. Missing file or fields fall back to the defaults below. */
public final class EywConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static EywConfig instance = new EywConfig();

	/** When false, new worlds are created as normal Minecraft worlds. */
	public boolean enabled = true;
	/** Side length of the starting square, in blocks. */
	public int startSize = 1;
	public int taskBlocks = 1;
	public int goalBlocks = 10;
	public int challengeBlocks = 50;
	public int hiddenBlocks = 100;
	/**
	 * When true each block earned pushes every edge out by one, so the side is {@code startSize + 2 * blocks} and the
	 * centre stays in the middle. When false the side grows by one per block.
	 */
	public boolean growEachSide = true;
	public boolean affectNether = true;
	public boolean announce = true;
	/** A world border on the edge of the unlocked area. The eyw:world_border game rule must be on as well. */
	public boolean worldBorder = true;
	/** A chime for everyone and sparkles along the new edge each time the world grows. */
	public boolean growEffects = true;
	/** Client: the banner at the top of the screen for advancements and their steps. Replaces the vanilla toast. */
	public boolean showBanner = true;
	/** Client: the small world-size readout in the corner. */
	public boolean showReadout = true;
	/** Upper bound on time spent revealing terrain per level per tick. */
	public int revealMillisPerTick = 8;
	/**
	 * A dedicated server creates its world before anyone can change a game rule, so this switches easy start off there.
	 * Easy start applies only when both this and the game rule are on.
	 */
	public boolean easyStart = true;
	/** With easy start on, the most solid blocks a player has to dig before reaching wood. */
	public int easyStartMaxDig = 5;
	/**
	 * When true the centre is placed where the feasibility check finds the most advancements reachable, which usually
	 * means within a few hundred blocks of a stronghold. When false it is placed near the world origin.
	 */
	public boolean feasibleStart = true;
	/**
	 * When every advancement the current size allows has been earned and others lie further out, the world grows to
	 * the nearest of them. With this on no advancement is ever off the map. When false the world stops at what was earned.
	 */
	public boolean keepGrowing = true;
	/** Limits on the search for a starting column with wood. */
	public int startSearchChunks = 625;
	public int startSearchSeconds = 30;
	/** How many chunks out from the centre /eyw feasibility counts real blocks. Past that, ores are assumed. */
	public int feasibilityScanChunks = 4;

	public static EywConfig get() {
		return instance;
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("eyw.json");
		try {
			if (Files.exists(path)) {
				EywConfig read = GSON.fromJson(Files.readString(path), EywConfig.class);
				if (read != null) {
					instance = read;
				}
			}
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(instance));
		} catch (IOException | RuntimeException e) {
			EarnYourWorld.LOGGER.error("Could not read {}; using defaults", path, e);
		}
	}

	/** The size players talk in: the starting size plus every block earned. One step of it moves every edge. */
	public int sizeFor(final int points) {
		return this.startSize + points;
	}

	/** The fewest points that make the world at least this wide. */
	public int pointsForSide(final int side) {
		int each = this.growEachSide ? 2 : 1;
		return Math.max(0, (side - this.startSize + each - 1) / each);
	}

	public int sideFor(final int points) {
		long side = (long)this.startSize + (long)points * (this.growEachSide ? 2 : 1);
		return (int)Math.min(side, 59_999_968L);
	}
}
