package dev.eyw;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;

/**
 * Chooses the starting column for a new world and switches the mod on for it.
 *
 * <p>Vanilla picks the world spawn by generating chunks and inspecting them. Those chunks would exist
 * before the centre is known, so the search here asks the generator for terrain heights without generating anything.
 */
public final class SpawnPicker {
	private static final int SEARCH_RADIUS = 160;
	private static final int SEARCH_STEP = 4;

	public static void setUpNewWorld(final ServerLevel level, final ServerLevelData levelData) {
		ServerChunkCache chunkSource = level.getChunkSource();
		ChunkGenerator generator = chunkSource.getGenerator();
		RandomState randomState = chunkSource.randomState();
		ChunkPos origin = generator.getOrigin(randomState);
		int originX = origin.getMiddleBlockX();
		int originZ = origin.getMiddleBlockZ();

		int x = originX;
		int z = originZ;
		search:
		for (int radius = 0; radius <= SEARCH_RADIUS; radius += SEARCH_STEP) {
			for (int dz = -radius; dz <= radius; dz += SEARCH_STEP) {
				for (int dx = -radius; dx <= radius; dx += SEARCH_STEP) {
					boolean onRing = Math.abs(dx) == radius || Math.abs(dz) == radius;
					if (onRing && isDryLand(level, generator, randomState, originX + dx, originZ + dz)) {
						x = originX + dx;
						z = originZ + dz;
						break search;
					}
				}
			}
		}

		int y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, randomState);
		levelData.setSpawn(LevelData.RespawnData.of(level.dimension(), new BlockPos(x, y, z), 0.0F, 0.0F));
		// Players must appear on the centre column, not scattered around it.
		level.getGameRules().set(GameRules.RESPAWN_RADIUS, 0, level.getServer());

		EywState state = level.getDataStorage().computeIfAbsent(EywState.TYPE);
		state.activate(x, z);
		Runtime.publish(state);
		EarnYourWorld.LOGGER.info("New world starts on the column at x={}, z={}", x, z);
	}

	private static boolean isDryLand(final ServerLevel level, final ChunkGenerator generator, final RandomState randomState, final int x, final int z) {
		int surface = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, randomState);
		int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, randomState);
		return surface == floor && surface > generator.getSeaLevel() && surface > level.getMinY();
	}

	private SpawnPicker() {
	}
}
