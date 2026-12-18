package dev.eyw.client;

import java.util.List;
import java.util.Locale;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * The coordinates the debug screen shows: counted from the first block, so home is 0, 0 wherever the mod put the
 * centre. Display only; commands and everything else in the game keep the true numbers.
 */
public final class ShownCoords {
	public static int offsetX(final ResourceKey<Level> dimension) {
		return ClientState.active() ? offset(dimension, ClientState.status.homeX()) : 0;
	}

	public static int offsetZ(final ResourceKey<Level> dimension) {
		return ClientState.active() ? offset(dimension, ClientState.status.homeZ()) : 0;
	}

	private static int offset(final ResourceKey<Level> dimension, final int centre) {
		if (dimension == Level.OVERWORLD) {
			return centre;
		}
		// The same division the game uses for portals, so shown Nether coordinates are still shown overworld ones / 8.
		return dimension == Level.NETHER ? Math.floorDiv(centre, 8) : 0;
	}

	/** The debug screen's "XYZ" and "Block" lines for a true position. */
	public static List<String> positionLines(final ResourceKey<Level> dimension, final double x, final double y, final double z) {
		int offX = offsetX(dimension);
		int offZ = offsetZ(dimension);
		int bx = Mth.floor(x);
		int by = Mth.floor(y);
		int bz = Mth.floor(z);
		String block = String.format(Locale.ROOT, "Block: %d %d %d", bx - offX, by, bz - offZ);
		if (offX != 0 || offZ != 0) {
			block += String.format(Locale.ROOT, " (true %d %d %d)", bx, by, bz);
		}
		return List.of(String.format(Locale.ROOT, "XYZ: %.3f / %.5f / %.3f", x - offX, y, z - offZ), block);
	}

	private ShownCoords() {
	}
}
