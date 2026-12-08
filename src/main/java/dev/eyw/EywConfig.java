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
	/** When true each block is added to every side (side grows by 2); otherwise the side grows by 1 per block. */
	public boolean growEachSide = false;
	public boolean affectNether = true;
	public boolean announce = true;
	/** Upper bound on time spent revealing terrain per level per tick. */
	public int revealMillisPerTick = 8;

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

	public int sideFor(final int points) {
		long side = (long)this.startSize + (long)points * (this.growEachSide ? 2 : 1);
		return (int)Math.min(side, 59_999_968L);
	}
}
