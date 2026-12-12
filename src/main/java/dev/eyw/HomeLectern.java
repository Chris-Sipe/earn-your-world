package dev.eyw;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** The lectern on the first column and the book it holds. Server thread only. */
public final class HomeLectern {
	public static BlockPos place(final ServerLevel overworld, final EywState state) {
		return Homecoming.home(overworld.getServer(), state);
	}

	public static void remove(final ServerLevel overworld, final EywState state) {
	}

	private HomeLectern() {
	}
}
