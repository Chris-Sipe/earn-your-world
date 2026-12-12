package dev.eyw;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;

/**
 * Keeps the vanilla world border on the edge of the unlocked square, so players cannot walk or build off it.
 * Checked every tick rather than pushed on change: the game rule, the config and /worldborder can all move it.
 */
public final class Border {
	private static final int GROW_TICKS = 40;

	/** Whether any column of the chunk is inside the border. Vanilla's own test wants the whole chunk inside. */
	public static boolean touches(final net.minecraft.world.level.border.WorldBorder border, final net.minecraft.world.level.ChunkPos pos) {
		return pos.getMaxBlockX() + 1 > border.getMinX() && pos.getMinBlockX() < border.getMaxX()
			&& pos.getMaxBlockZ() + 1 > border.getMinZ() && pos.getMinBlockZ() < border.getMaxZ();
	}

	public static void tick(final MinecraftServer server) {
		Runtime.Snapshot snapshot = Runtime.snapshot();
		// An opened world has the game's own border back, and whatever its owner does with it afterwards.
		if (snapshot == null || snapshot.open() || Runtime.state(server) == null) {
			return;
		}
		boolean enabled = EywConfig.get().worldBorder && server.overworld().getGameRules().get(EywRules.WORLD_BORDER);
		apply(server, Level.OVERWORLD, snapshot, enabled);
		apply(server, Level.NETHER, snapshot, enabled);
	}

	private static void apply(final MinecraftServer server, final ResourceKey<Level> dimension, final Runtime.Snapshot snapshot, final boolean enabled) {
		ServerLevel level = server.getLevel(dimension);
		Region region = Runtime.regionFor(dimension, snapshot);
		if (level == null || region == null) {
			return;
		}
		WorldBorder border = level.getWorldBorder();
		if (!enabled) {
			// Only undo a border this mod could have set: one sitting exactly on the square.
			if (border.getLerpTarget() == region.side()) {
				border.setSize(WorldBorder.MAX_SIZE);
			}
			return;
		}
		double centerX = (region.minX() + region.maxX() + 1) / 2.0;
		double centerZ = (region.minZ() + region.maxZ() + 1) / 2.0;
		if (border.getCenterX() != centerX || border.getCenterZ() != centerZ) {
			border.setCenter(centerX, centerZ);
		}
		// The red tint that warns of a nearby border would cover the whole screen in a world a few blocks wide.
		if (border.getWarningBlocks() != 0) {
			border.setWarningBlocks(0);
		}
		double target = region.side();
		if (border.getLerpTarget() != target) {
			double current = border.getSize();
			if (current < target && target - current <= 512) {
				border.lerpSizeBetween(current, target, GROW_TICKS, level.getGameTime());
			} else {
				border.setSize(target);
			}
		}
	}

	/** Puts the game's own border back in every dimension the mod had one in. Done once, when the world is opened. */
	public static void release(final MinecraftServer server) {
		for (ResourceKey<Level> dimension : java.util.List.of(Level.OVERWORLD, Level.NETHER)) {
			ServerLevel level = server.getLevel(dimension);
			if (level != null) {
				WorldBorder border = level.getWorldBorder();
				border.setCenter(0.0, 0.0);
				border.setSize(WorldBorder.MAX_SIZE);
				border.setWarningBlocks(5);
			}
		}
	}

	private Border() {
	}
}
