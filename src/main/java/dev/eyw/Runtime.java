package dev.eyw;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** The unlocked area as seen by chunk generation threads. Replaced, never mutated. */
public final class Runtime {
	/** @param open the world has been opened by its players: the square is no limit any more, only what is still to be revealed */
	public record Snapshot(int centerX, int centerZ, int side, boolean open) {
	}

	/** Side of an opened world: wider than the game's own world border, so every chunk is inside. */
	public static final int OPEN_SIDE = 60_000_000;

	private static volatile @Nullable Snapshot snapshot;

	public static @Nullable Snapshot snapshot() {
		return snapshot;
	}

	/**
	 * Whether the mod is still shaping this world. False in a world the mod does not own and in one that has been
	 * opened, where only the revealing of already hidden terrain goes on.
	 */
	public static boolean limiting() {
		Snapshot s = snapshot;
		return s != null && !s.open();
	}

	public static void clear() {
		snapshot = null;
	}

	public static @Nullable EywState state(final MinecraftServer server) {
		EywState state = server.overworld().getDataStorage().get(EywState.TYPE);
		return state != null && state.active() ? state : null;
	}

	/** Publishes the saved state to generation threads. Must be called on the server thread. */
	public static void publish(final @Nullable EywState state) {
		if (state == null || !state.active()) {
			snapshot = null;
		} else if (state.stage() == EywState.Stage.OPENED) {
			publishOpen(state, OPEN_SIDE);
		} else {
			snapshot = new Snapshot(state.centerX(), state.centerZ(), EywConfig.get().sideFor(state.points()), false);
		}
	}

	/** An opened world whose edge has got as far as {@code side}; {@link #OPEN_SIDE} once it is all open. */
	public static void publishOpen(final EywState state, final int side) {
		snapshot = new Snapshot(state.centerX(), state.centerZ(), Math.min(side, OPEN_SIDE), true);
	}

	/** The unlocked square in the given dimension, or null if that dimension is left alone. */
	public static @Nullable Region regionFor(final ResourceKey<Level> dimension, final Snapshot s) {
		return regionFor(dimension, s, s.side());
	}

	public static @Nullable Region regionFor(final ResourceKey<Level> dimension, final Snapshot s, final int side) {
		if (dimension == Level.OVERWORLD) {
			return Region.of(s.centerX(), s.centerZ(), side);
		}
		if (dimension == Level.NETHER && EywConfig.get().affectNether) {
			// Nether coordinates are overworld / 8, so portals built inside the overworld square land inside this one.
			return Region.of(Math.floorDiv(s.centerX(), 8), Math.floorDiv(s.centerZ(), 8), side);
		}
		return null;
	}

	private Runtime() {
	}
}
