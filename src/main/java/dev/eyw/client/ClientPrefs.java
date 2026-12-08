package dev.eyw.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.eyw.EarnYourWorld;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

/** Choices made on the list screen, kept between sessions in config/eyw-client.json. */
public final class ClientPrefs {
	public static final int MAX_PINS = 3;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static ClientPrefs instance = new ClientPrefs();

	/** "STATUS", "NAME" or "POINTS". */
	public String sort = "STATUS";
	/** Show whether this world can reach each advancement yet. Off by default: it gives away what is nearby. */
	public boolean hints = false;
	/** Advancement ids shown as goals on the HUD. */
	public List<String> pinned = new ArrayList<>();

	public static ClientPrefs get() {
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("eyw-client.json");
	}

	public static void load() {
		try {
			if (Files.exists(path())) {
				ClientPrefs read = GSON.fromJson(Files.readString(path()), ClientPrefs.class);
				if (read != null) {
					instance = read;
					if (instance.pinned == null) {
						instance.pinned = new ArrayList<>();
					}
					if (instance.sort == null) {
						instance.sort = "STATUS";
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			EarnYourWorld.LOGGER.error("Could not read {}; using defaults", path(), e);
		}
	}

	public void save() {
		try {
			Files.createDirectories(path().getParent());
			Files.writeString(path(), GSON.toJson(this));
		} catch (IOException e) {
			EarnYourWorld.LOGGER.error("Could not write {}", path(), e);
		}
	}

	/** Returns false when the goal list is full. */
	public boolean togglePin(final String id) {
		if (!this.pinned.remove(id)) {
			if (this.pinned.size() >= MAX_PINS) {
				return false;
			}
			this.pinned.add(id);
		}
		this.save();
		return true;
	}
}
