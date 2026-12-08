package dev.eyw;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import org.jspecify.annotations.Nullable;

/**
 * Chooses the starting column for a new world and switches the mod on for it.
 *
 * <p>A start is only playable if the player can make a crafting table and a wooden pickaxe from what the first two
 * world sizes contain. The search generates nearby chunks as far as the FEATURES step, which places trees and
 * structures but stops before LIGHT, where carving happens, and reads the real blocks of each column.
 * It runs before the mod is switched on, so nothing is carved until the centre is known.
 */
public final class SpawnPicker {
	/** Planks for a crafting table. A log counts as four. */
	private static final int WOOD_FOR_TABLE = 4;
	/** Table, three planks for the pickaxe head and two for its sticks. */
	private static final int WOOD_FOR_PICKAXE = 9;
	private static final int FALLBACK_RADIUS = 160;
	private static final int FALLBACK_STEP = 4;
	/** How far from the nearest stronghold candidate centres are placed, in blocks. */
	private static final int[] ANCHOR_DISTANCES = {250, 600};

	/** A playable starting column. {@code dig} is how many solid blocks lie above the first wood. */
	public record Start(int x, int y, int z, int dig) {
	}

	/** Set when a new world is being created and still needs its centre. See {@link #finishNewWorld}. */
	private static boolean pending;

	/**
	 * Called where vanilla would search for the first spawn. Only the overworld exists at that moment, and judging a
	 * centre needs the Nether too, so this leaves a placeholder and the real choice is made once every level is created.
	 */
	public static void beginNewWorld(final ServerLevel level, final ServerLevelData levelData) {
		ChunkPos origin = level.getChunkSource().getGenerator().getOrigin(level.getChunkSource().randomState());
		levelData.setSpawn(LevelData.RespawnData.of(level.dimension(), origin.getMiddleBlockPosition(64), 0.0F, 0.0F));
		pending = true;
	}

	/** Called after all levels are created. Does nothing unless {@link #beginNewWorld} ran for this server start. */
	public static void finishNewWorld(final MinecraftServer server) {
		if (pending) {
			pending = false;
			setUpNewWorld(server.overworld(), server.getWorldData().overworldData());
		}
	}

	private static void setUpNewWorld(final ServerLevel level, final ServerLevelData levelData) {
		ServerChunkCache chunkSource = level.getChunkSource();
		ChunkGenerator generator = chunkSource.getGenerator();
		RandomState randomState = chunkSource.randomState();
		EywConfig config = EywConfig.get();
		ChunkPos origin = generator.getOrigin(randomState);
		int[] verified = VerifiedSeeds.centre(level.getSeed());
		if (config.feasibleStart && verified != null) {
			origin = ChunkPos.containing(new BlockPos(verified[0], 64, verified[1]));
			EarnYourWorld.LOGGER.info("This seed is on the verified list; starting near x={}, z={}", verified[0], verified[1]);
		} else if (config.feasibleStart) {
			origin = pickAnchor(level, origin);
		}
		boolean easy = config.easyStart && level.getGameRules().get(EywRules.EASY_START);

		long started = System.nanoTime();
		Start start = findStart(level, origin, easy ? config.easyStartMaxDig : Integer.MAX_VALUE, config.startSearchChunks, config.startSearchSeconds);
		long millis = (System.nanoTime() - started) / 1_000_000L;
		int x;
		int y;
		int z;
		if (start != null) {
			x = start.x();
			y = start.y();
			z = start.z();
			EarnYourWorld.LOGGER.info("New world starts on the column at x={}, z={}; wood is {} block(s) down ({} ms)", x, z, start.dig(), millis);
		} else {
			BlockPos fallback = dryLand(level, generator, randomState, origin);
			x = fallback.getX();
			y = fallback.getY();
			z = fallback.getZ();
			EarnYourWorld.LOGGER.warn("No starting column with wood found in the search area ({} ms). Starting at x={}, z={}; this world may need /eyw add to get going", millis, x, z);
		}

		levelData.setSpawn(LevelData.RespawnData.of(level.dimension(), new BlockPos(x, y, z), 0.0F, 0.0F));
		// Players must appear on the centre column, not scattered around it.
		level.getGameRules().set(GameRules.RESPAWN_RADIUS, 0, level.getServer());

		EywState state = level.getDataStorage().computeIfAbsent(EywState.TYPE);
		state.activate(x, z);
		Runtime.publish(state);

		if (config.feasibleStart) {
			Feasibility.Report report = Feasibility.analyse(level.getServer(), x, z);
			dev.eyw.net.Sync.remember(report);
			Feasibility.Entry end = report.entry("story/enter_the_end");
			EarnYourWorld.LOGGER.info(
				"From this centre {} of {} advancements are reachable; the End {}",
				report.reachableCount(), report.entries().size(),
				end != null && end.reachable() ? "opens once the world is " + end.need().side() + " wide" : "is out of reach"
			);
			Feasibility.blockedByReason(report).forEach((why, entries) -> EarnYourWorld.LOGGER.info(
				"Out of reach: {} ({})", String.join(", ", entries.stream().map(e -> e.id().getPath()).toList()), why
			));
		}
	}

	/**
	 * Chooses the area to start in. A centre near the world origin is usually too far from every stronghold for the End
	 * to come into reach, so candidates are placed around the nearest stronghold and each is scored with the quick
	 * feasibility pass. The origin stays in the running and wins ties.
	 */
	private static ChunkPos pickAnchor(final ServerLevel level, final ChunkPos origin) {
		long started = System.nanoTime();
		MinecraftServer server = level.getServer();
		BlockPos originPos = origin.getMiddleBlockPosition(64);
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Holder<Structure> stronghold = structures.get(BuiltinStructures.STRONGHOLD).orElse(null);
		Pair<BlockPos, Holder<Structure>> nearest = stronghold == null
			? null
			: level.getChunkSource().getGenerator().findNearestMapStructure(level, HolderSet.direct(stronghold), originPos, 100, false);
		if (nearest == null) {
			return origin;
		}

		List<BlockPos> candidates = new ArrayList<>();
		candidates.add(originPos);
		BlockPos hold = nearest.getFirst();
		for (int distance : ANCHOR_DISTANCES) {
			for (int step = 0; step < 8; step++) {
				double angle = Math.PI / 4 * step;
				candidates.add(new BlockPos(hold.getX() + (int)Math.round(Math.cos(angle) * distance), 64, hold.getZ() + (int)Math.round(Math.sin(angle) * distance)));
			}
		}

		Feasibility.Shared shared = new Feasibility.Shared();
		BlockPos best = originPos;
		long bestScore = -1;
		for (BlockPos candidate : candidates) {
			Feasibility.Report report = Feasibility.analyse(server, candidate.getX(), candidate.getZ(), shared, false);
			if (report.reachableCount() > bestScore) {
				bestScore = report.reachableCount();
				best = candidate;
			}
		}
		EarnYourWorld.LOGGER.info(
			"Scored {} candidate centres in {} ms; best is near x={}, z={} with {} advancements reachable (stronghold at x={}, z={})",
			candidates.size(), (System.nanoTime() - started) / 1_000_000L, best.getX(), best.getZ(), bestScore, hold.getX(), hold.getZ()
		);
		return ChunkPos.containing(best);
	}

	/** Searches chunks in growing rings around the origin for the nearest playable column. */
	private static @Nullable Start findStart(final ServerLevel level, final ChunkPos origin, final int maxDig, final int maxChunks, final int maxSeconds) {
		long deadline = System.nanoTime() + maxSeconds * 1_000_000_000L;
		int scanned = 0;
		for (int radius = 0; scanned < maxChunks; radius++) {
			for (int dz = -radius; dz <= radius; dz++) {
				for (int dx = -radius; dx <= radius; dx++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
						continue;
					}
					if (scanned++ >= maxChunks || System.nanoTime() > deadline) {
						return null;
					}
					ChunkAccess chunk = level.getChunkSource().getChunk(origin.x() + dx, origin.z() + dz, ChunkStatus.FEATURES, true);
					Start start = chunk == null ? null : scanChunk(level, chunk, maxDig);
					if (start != null) {
						return start;
					}
				}
			}
		}
		return null;
	}

	/**
	 * Finds a column in the chunk whose own blocks give a crafting table and whose 3x3 square (the size after the first
	 * advancement) gives a pickaxe. Prefers the column needing the least digging.
	 */
	static @Nullable Start scanChunk(final ServerLevel level, final ChunkAccess chunk, final int maxDig) {
		int[] wood = new int[256];
		int[] dig = new int[256];
		int[] top = new int[256];
		for (int lz = 0; lz < 16; lz++) {
			for (int lx = 0; lx < 16; lx++) {
				scanColumn(level, chunk, lx, lz, wood, dig, top);
			}
		}

		Start best = null;
		// The chunk's outer ring is skipped so the 3x3 square stays inside this chunk.
		for (int lz = 1; lz < 15; lz++) {
			for (int lx = 1; lx < 15; lx++) {
				int i = lz * 16 + lx;
				if (wood[i] < WOOD_FOR_TABLE || dig[i] > maxDig) {
					continue;
				}
				int square = 0;
				for (int oz = -16; oz <= 16; oz += 16) {
					square += wood[i + oz - 1] + wood[i + oz] + wood[i + oz + 1];
				}
				if (square >= WOOD_FOR_PICKAXE && (best == null || dig[i] < best.dig())) {
					best = new Start(chunk.getPos().getMinBlockX() + lx, top[i] + 1, chunk.getPos().getMinBlockZ() + lz, dig[i]);
				}
			}
		}
		return best;
	}

	/** Walks one column from the top down, as a player digging by hand would, and records the wood they can reach. */
	private static void scanColumn(final ServerLevel level, final ChunkAccess chunk, final int lx, final int lz, final int[] wood, final int[] dig, final int[] top) {
		int i = lz * 16 + lx;
		int solidAbove = 0;
		int found = 0;
		int firstWoodDig = Integer.MAX_VALUE;
		boolean seenTop = false;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		LevelChunkSection[] sections = chunk.getSections();
		for (int sectionIndex = sections.length - 1; sectionIndex >= 0; sectionIndex--) {
			LevelChunkSection section = sections[sectionIndex];
			if (section.hasOnlyAir()) {
				continue;
			}
			int baseY = level.getSectionYFromSectionIndex(sectionIndex) << 4;
			for (int ly = 15; ly >= 0; ly--) {
				BlockState state = section.getBlockState(lx, ly, lz);
				if (state.isAir()) {
					continue;
				}
				int y = baseY + ly;
				if (!seenTop) {
					seenTop = true;
					top[i] = y;
					// Never start in water or on something the player would sink through.
					if (!state.getFluidState().isEmpty()) {
						wood[i] = 0;
						dig[i] = Integer.MAX_VALUE;
						return;
					}
				}
				// Lava or bedrock ends the dig; wood below it does not count.
				if (state.getFluidState().is(Fluids.LAVA) || state.getFluidState().is(Fluids.FLOWING_LAVA) || state.getDestroySpeed(level, pos.set(lx, y, lz)) < 0.0F) {
					wood[i] = found;
					dig[i] = firstWoodDig;
					return;
				}
				int value = state.is(BlockTags.LOGS) ? 4 : state.is(BlockTags.PLANKS) ? 1 : 0;
				if (value > 0) {
					found += value;
					firstWoodDig = Math.min(firstWoodDig, solidAbove);
				} else if (state.isSolid() && !state.is(BlockTags.LEAVES)) {
					solidAbove++;
				}
			}
		}
		wood[i] = found;
		dig[i] = firstWoodDig;
	}

	/** Used when no wood is found: the nearest dry land by generator height, without generating chunks. */
	private static BlockPos dryLand(final ServerLevel level, final ChunkGenerator generator, final RandomState randomState, final ChunkPos origin) {
		int originX = origin.getMiddleBlockX();
		int originZ = origin.getMiddleBlockZ();
		int x = originX;
		int z = originZ;
		search:
		for (int radius = 0; radius <= FALLBACK_RADIUS; radius += FALLBACK_STEP) {
			for (int dz = -radius; dz <= radius; dz += FALLBACK_STEP) {
				for (int dx = -radius; dx <= radius; dx += FALLBACK_STEP) {
					boolean onRing = Math.abs(dx) == radius || Math.abs(dz) == radius;
					if (onRing && isDryLand(level, generator, randomState, originX + dx, originZ + dz)) {
						x = originX + dx;
						z = originZ + dz;
						break search;
					}
				}
			}
		}
		return new BlockPos(x, generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, randomState), z);
	}

	private static boolean isDryLand(final ServerLevel level, final ChunkGenerator generator, final RandomState randomState, final int x, final int z) {
		int surface = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, randomState);
		int floor = generator.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, randomState);
		return surface == floor && surface > generator.getSeaLevel() && surface > level.getMinY();
	}

	private SpawnPicker() {
	}
}
