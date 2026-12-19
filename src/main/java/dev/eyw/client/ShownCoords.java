package dev.eyw.client;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.components.debug.DebugFact;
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

	/** The debug screen's "XYZ" fact for a true position. */
	public static void xyz(final DebugFact fact, final ResourceKey<Level> dimension, final double x, final double y, final double z) {
		fact.formattedValue("%.3f", x - offsetX(dimension)).text(" / ").formattedValue("%.5f", y).text(" / ").formattedValue("%.3f", z - offsetZ(dimension));
	}

	/** The debug screen's "Block" fact for a true position: counted from home, with the true block after it when they differ. */
	public static void block(final DebugFact fact, final ResourceKey<Level> dimension, final double x, final double y, final double z) {
		int offX = offsetX(dimension);
		int offZ = offsetZ(dimension);
		int bx = Mth.floor(x);
		int by = Mth.floor(y);
		int bz = Mth.floor(z);
		fact.value(bx - offX).text(" ").value(by).text(" ").value(bz - offZ);
		if (offX != 0 || offZ != 0) {
			fact.text(String.format(Locale.ROOT, " (true %d %d %d)", bx, by, bz));
		}
	}

	/** Both facts as the lines the debug screen shows. */
	public static List<String> positionLines(final ResourceKey<Level> dimension, final double x, final double y, final double z) {
		DebugFact xyz = new DebugFact();
		xyz(xyz, dimension, x, y, z);
		DebugFact block = new DebugFact();
		block(block, dimension, x, y, z);
		return List.of("XYZ: " + xyz.result().getString(), "Block: " + block.result().getString());
	}

	private ShownCoords() {
	}
}
