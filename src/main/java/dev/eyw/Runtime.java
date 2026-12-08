package dev.eyw;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** The unlocked area as seen by chunk generation threads. Replaced, never mutated. */
public final class Runtime {
	public record Snapshot(int centerX, int centerZ, int side) {
	}

	private static volatile @Nullable Snapshot snapshot;

	public static @Nullable Snapshot snapshot() {
		return snapshot;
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
		snapshot = state == null || !state.active() ? null : new Snapshot(state.centerX(), state.centerZ(), EywConfig.get().sideFor(state.points()));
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
