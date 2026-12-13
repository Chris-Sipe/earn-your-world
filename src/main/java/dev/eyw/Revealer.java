package dev.eyw;

import net.minecraft.core.Direction;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.block.Block;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.TagValueInput;

/** Puts stashed terrain back into loaded chunks as the unlocked area grows. Server thread only. */
public final class Revealer {
	// Tell clients, but do not run neighbour updates or placement logic: revealed terrain should sit exactly as generated.
	private static final int PLACE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_ON_PLACE;

	/**
	 * When at least this many columns of a chunk open at once, clients get the finished chunk in one packet instead of
	 * one update per block. A client applies and lights block updates one at a time, which stutters badly when a whole
	 * ring of chunks appears; a chunk packet is what normal chunk loading uses.
	 */
	private static final int BULK_COLUMNS = 16;
	/** Ticks between filling a chunk and sending it, so the light engine has usually caught up. */
	private static final int RESEND_DELAY = 3;
	/**
	 * Ticks after a quiet fill at which the light of the chunk and its eight neighbours is sent again. The game only
	 * sends light changes for chunks on the rim of a player's view and expects clients to work out the rest from block
	 * updates, which a quiet fill does not send. Each later fill next door pushes this back, so it goes out once things settle.
	 */
	private static final int RELIGHT_DELAY = 20;
	private static final int QUIET_FLAGS = PLACE_FLAGS & ~Block.UPDATE_CLIENTS;

	private static final class LevelQueue {
		/** Chunks filled quietly, waiting to be sent whole: packed position to the tick they are due. */
		final Long2IntOpenHashMap resend = new Long2IntOpenHashMap();
		/** Chunks whose light is sent again once filling nearby has settled: packed position to the tick they are due. */
		final Long2IntOpenHashMap relight = new Long2IntOpenHashMap();
		final LongOpenHashSet loaded = new LongOpenHashSet();
		final LongArrayList work = new LongArrayList();
		int workIndex;
		boolean dirty;
	}

	private static final Map<ResourceKey<Level>, LevelQueue> QUEUES = new HashMap<>();

	public static void clear() {
		QUEUES.clear();
	}

	public static void markAllDirty() {
		QUEUES.values().forEach(q -> q.dirty = true);
	}

	public static void onChunkLoad(final ServerLevel level, final LevelChunk chunk) {
		if (chunk.hasAttached(ChunkStash.TYPE)) {
			LevelQueue queue = QUEUES.computeIfAbsent(level.dimension(), k -> new LevelQueue());
			queue.loaded.add(chunk.getPos().pack());
			queue.dirty = true;
		}
	}

	public static void onChunkUnload(final ServerLevel level, final LevelChunk chunk) {
		LevelQueue queue = QUEUES.get(level.dimension());
		if (queue != null) {
			queue.loaded.remove(chunk.getPos().pack());
		}
	}

	public static void tick(final ServerLevel level) {
		LevelQueue queue = QUEUES.get(level.dimension());
		Runtime.Snapshot snapshot = Runtime.snapshot();
		if (queue == null || snapshot == null) {
			return;
		}
		Region region = Runtime.regionFor(level.dimension(), snapshot);
		if (region == null) {
			return;
		}

		if (queue.dirty) {
			queue.dirty = false;
			rebuildWork(level, queue, snapshot, region);
		}

		sendDue(level, queue);
		long deadline = System.nanoTime() + EywConfig.get().revealMillisPerTick * 1_000_000L;
		while (queue.workIndex < queue.work.size()) {
			long packed = queue.work.getLong(queue.workIndex++);
			LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(packed), ChunkPos.getZ(packed));
			if (chunk != null) {
				reveal(level, chunk, snapshot, region);
			}
			if (System.nanoTime() >= deadline) {
				break;
			}
		}
	}

	private static void sendDue(final ServerLevel level, final LevelQueue queue) {
		sendDue(level, queue.resend, true);
		sendDue(level, queue.relight, false);
	}

	private static void sendDue(final ServerLevel level, final Long2IntOpenHashMap due, final boolean wholeChunk) {
		if (due.isEmpty()) {
			return;
		}
		int now = level.getServer().getTickCount();
		for (ObjectIterator<Long2IntMap.Entry> it = due.long2IntEntrySet().fastIterator(); it.hasNext();) {
			Long2IntMap.Entry entry = it.next();
			if (entry.getIntValue() > now) {
				continue;
			}
			// Read the key first: a fast iterator reuses its entry, and removal invalidates it.
			long packed = entry.getLongKey();
			it.remove();
			LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(packed), ChunkPos.getZ(packed));
			if (chunk == null) {
				continue;
			}
			List<ServerPlayer> watching = level.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false);
			if (!watching.isEmpty()) {
				Packet<?> packet = wholeChunk
					? new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null)
					: new ClientboundLightUpdatePacket(chunk.getPos(), level.getLightEngine(), null, null);
				for (ServerPlayer player : watching) {
					player.connection.send(packet);
				}
			}
		}
	}

	/** Reveals everything pending in loaded chunks of this level immediately, ignoring the per-tick budget. */
	public static void flush(final ServerLevel level) {
		LevelQueue queue = QUEUES.get(level.dimension());
		Runtime.Snapshot snapshot = Runtime.snapshot();
		if (queue == null || snapshot == null) {
			return;
		}
		Region region = Runtime.regionFor(level.dimension(), snapshot);
		if (region == null) {
			return;
		}
		for (long packed : queue.loaded.toLongArray()) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(packed), ChunkPos.getZ(packed));
			if (chunk != null) {
				reveal(level, chunk, snapshot, region);
			}
		}
	}

	/** Brings one loaded chunk up to date immediately. */
	public static void sync(final ServerLevel level, final LevelChunk chunk) {
		Runtime.Snapshot snapshot = Runtime.snapshot();
		Region region = snapshot == null ? null : Runtime.regionFor(level.dimension(), snapshot);
		if (region != null) {
			reveal(level, chunk, snapshot, region);
		}
	}

	private static void rebuildWork(final ServerLevel level, final LevelQueue queue, final Runtime.Snapshot snapshot, final Region region) {
		queue.work.clear();
		queue.workIndex = 0;
		for (long packed : queue.loaded) {
			ChunkPos pos = ChunkPos.unpack(packed);
			if (region.intersectsChunk(pos)) {
				queue.work.add(packed);
			}
		}
		// Nearest chunks first, so terrain grows outward from the centre.
		int centerChunkX = SectionPos.blockToSectionCoord((region.minX() + region.maxX()) / 2);
		int centerChunkZ = SectionPos.blockToSectionCoord((region.minZ() + region.maxZ()) / 2);
		queue.work.sort((a, b) -> Long.compare(distanceSq(a, centerChunkX, centerChunkZ), distanceSq(b, centerChunkX, centerChunkZ)));
	}

	/**
	 * Water and lava are held at the edge ({@code FlowingFluidMixin}). When the columns beyond it open, nothing tells
	 * that liquid the wall has gone, because revealed blocks are placed without neighbour updates. So every liquid
	 * block in a column of the old edge that borders a newly opened column is scheduled to look again.
	 */
	private static void wakeHeldLiquid(final ServerLevel level, final Region previous, final int baseX, final int baseZ, final int[] opening, final int openCount) {
		LongOpenHashSet edge = new LongOpenHashSet();
		for (int i = 0; i < openCount; i++) {
			int x = baseX + (opening[i] & 15);
			int z = baseZ + (opening[i] >> 4);
			for (Direction side : Direction.Plane.HORIZONTAL) {
				if (previous.contains(x + side.getStepX(), z + side.getStepZ())) {
					edge.add(ChunkPos.pack(x + side.getStepX(), z + side.getStepZ()));
				}
			}
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (long column : edge) {
			int x = ChunkPos.getX(column);
			int z = ChunkPos.getZ(column);
			LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
			if (chunk == null) {
				continue;
			}
			int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
			for (int y = chunk.getMinY(); y <= top; y++) {
				FluidState fluid = chunk.getFluidState(pos.set(x, y, z));
				if (!fluid.isEmpty()) {
					level.scheduleTick(pos.immutable(), fluid.getType(), fluid.getType().getTickDelay(level));
				}
			}
		}
	}

	private static long distanceSq(final long packed, final int cx, final int cz) {
		long dx = ChunkPos.getX(packed) - cx;
		long dz = ChunkPos.getZ(packed) - cz;
		return dx * dx + dz * dz;
	}

	private static void reveal(final ServerLevel level, final LevelChunk chunk, final Runtime.Snapshot snapshot, final Region region) {
		ChunkStash stash = chunk.getAttached(ChunkStash.TYPE);
		if (stash == null) {
			return;
		}
		ChunkPos chunkPos = chunk.getPos();
		Region previous = Runtime.regionFor(level.dimension(), snapshot, stash.syncedSide());
		if (stash.syncedSide() >= snapshot.side() || previous == null || !region.intersectsChunk(chunkPos)) {
			return;
		}

		int baseX = chunkPos.getMinBlockX();
		int baseZ = chunkPos.getMinBlockZ();
		int[] opening = new int[256];
		int openCount = 0;
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				boolean inside = region.contains(baseX + x, baseZ + z);
				boolean open = inside && !previous.contains(baseX + x, baseZ + z);
				// A column opened earlier whose floor is still missing was blocked by water that had poured into it.
				if (open || inside && floorMissing(chunk, stash, baseX + x, baseZ + z)) {
					opening[openCount++] = z << 4 | x;
				}
			}
		}
		boolean any = openCount > 0;
		boolean bulk = openCount >= BULK_COLUMNS;
		int flags = bulk ? QUIET_FLAGS : PLACE_FLAGS;
		if (bulk) {
			LevelQueue levelQueue = QUEUES.get(level.dimension());
			if (levelQueue != null) {
				int now = level.getServer().getTickCount();
				levelQueue.resend.put(chunkPos.pack(), now + RESEND_DELAY);
				for (int dz = -1; dz <= 1; dz++) {
					for (int dx = -1; dx <= 1; dx++) {
						levelQueue.relight.put(ChunkPos.pack(chunkPos.x() + dx, chunkPos.z() + dz), now + RELIGHT_DELAY);
					}
				}
			}
		}

		if (any) {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			// Water or lava that poured off the old edge into these columns. Terrain is about to be written through it
			// without block updates, which would leave pieces of the flow cut off from their source and never told.
			LongArrayList poured = new LongArrayList();
			for (int i = 0; i < openCount; i++) {
				int x = opening[i] & 15;
				int z = opening[i] >> 4;
				int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
				for (int y = chunk.getMinY(); y <= top; y++) {
					if (chunk.getBlockState(pos.set(baseX + x, y, baseZ + z)).getBlock() instanceof LiquidBlock) {
						poured.add(pos.asLong());
					}
				}
			}
			for (ChunkStash.Section section : stash.sections()) {
				int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(section.index()));
				for (int y = 0; y < 16; y++) {
					for (int i = 0; i < openCount; i++) {
						int x = opening[i] & 15;
						int z = opening[i] >> 4;
						BlockState state = section.states().get(x, y, z);
						if (state.isAir()) {
							continue;
						}
						pos.set(baseX + x, baseY + y, baseZ + z);
						// Never overwrite something a player built out into the void. Water and lava do not count: they pour
						// off the edge into columns that are still void, and would otherwise keep the whole column empty.
						BlockState existing = chunk.getBlockState(pos);
						if (existing.isAir() || existing.getBlock() instanceof LiquidBlock) {
							level.setBlock(pos, state, flags);
							// Placed without neighbour updates, water over magma or soul sand would never be told to bubble.
							if (state.getBlock() instanceof LiquidBlock && state.getFluidState().isSource() && bubbles(chunk.getBlockState(pos.below()))) {
								level.scheduleTick(pos.immutable(), state.getBlock(), 20);
							}
						}
					}
				}
			}
			// Now that the terrain is in, let what is left of the flow and everything around it react: cut-off water
			// drains, and lava that water reaches turns to stone.
			for (int i = 0; i < poured.size(); i++) {
				pos.set(poured.getLong(i));
				BlockState now = chunk.getBlockState(pos);
				BlockPos fixed = pos.immutable();
				if (!now.getFluidState().isEmpty()) {
					level.scheduleTick(fixed, now.getFluidState().getType(), now.getFluidState().getType().getTickDelay(level));
				}
				level.updateNeighborsAt(fixed, now.getBlock());
			}
			wakeHeldLiquid(level, previous, baseX, baseZ, opening, openCount);
		}

		List<CompoundTag> keptBlockEntities = new ArrayList<>();
		for (CompoundTag tag : stash.blockEntities()) {
			BlockPos bePos = new BlockPos(tag.getIntOr("x", 0), tag.getIntOr("y", 0), tag.getIntOr("z", 0));
			if (!region.contains(bePos.getX(), bePos.getZ())) {
				keptBlockEntities.add(tag);
				continue;
			}
			BlockState state = level.getBlockState(bePos);
			if (state.hasBlockEntity()) {
				// World generation marks block entities that carry no data yet with this id; they are created fresh.
				BlockEntity blockEntity = "DUMMY".equals(tag.getStringOr("id", "")) && state.getBlock() instanceof EntityBlock entityBlock
					? entityBlock.newBlockEntity(bePos, state)
					: BlockEntity.loadStatic(bePos, state, tag, level.registryAccess());
				if (blockEntity != null) {
					chunk.setBlockEntity(blockEntity);
				}
			}
		}

		// The wake-up the game gives fresh terrain: springs start to flow, plants check their footing.
		List<Long> keptPost = new ArrayList<>();
		for (long packed : stash.post()) {
			BlockPos at = BlockPos.of(packed);
			if (!region.contains(at.getX(), at.getZ())) {
				keptPost.add(packed);
				continue;
			}
			BlockState state = chunk.getBlockState(at);
			FluidState fluid = state.getFluidState();
			if (!fluid.isEmpty()) {
				level.scheduleTick(at, fluid.getType(), fluid.getType().getTickDelay(level));
			}
			if (state.getBlock() instanceof LiquidBlock) {
				level.scheduleTick(at, state.getBlock(), 1);
			} else if (!state.isAir()) {
				BlockState updated = Block.updateFromNeighbourShapes(state, level, at);
				if (updated != state) {
					level.setBlock(at, updated, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
				}
			}
		}
		List<Long> keptTicks = new ArrayList<>();
		for (long packed : stash.ticks()) {
			BlockPos at = BlockPos.of(packed);
			if (!region.contains(at.getX(), at.getZ())) {
				keptTicks.add(packed);
				continue;
			}
			BlockState state = chunk.getBlockState(at);
			FluidState fluid = state.getFluidState();
			if (!fluid.isEmpty()) {
				level.scheduleTick(at, fluid.getType(), fluid.getType().getTickDelay(level));
			}
			if (!state.isAir()) {
				level.scheduleTick(at, state.getBlock(), 1);
			}
		}

		List<CompoundTag> keptEntities = new ArrayList<>();
		List<CompoundTag> releasedEntities = new ArrayList<>();
		for (CompoundTag tag : stash.entities()) {
			ListTag entityPos = tag.getListOrEmpty("Pos");
			boolean inside = region.contains(Mth.floor(entityPos.getDoubleOr(0, 0.0)), Mth.floor(entityPos.getDoubleOr(2, 0.0)));
			(inside ? releasedEntities : keptEntities).add(tag);
		}
		if (!releasedEntities.isEmpty()) {
			try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(chunk.problemPath(), EarnYourWorld.LOGGER)) {
				level.addWorldGenChunkEntities(
					EntityType.loadEntitiesRecursive(TagValueInput.create(reporter, level.registryAccess(), releasedEntities), level, EntitySpawnReason.LOAD)
				);
			}
		}

		if (region.containsChunk(chunkPos)) {
			chunk.removeAttached(ChunkStash.TYPE);
			LevelQueue queue = QUEUES.get(level.dimension());
			if (queue != null) {
				queue.loaded.remove(chunkPos.pack());
			}
			if (stash.spawnPending()) {
				NaturalSpawner.spawnMobsForChunkGeneration(level, chunkPos.getWorldPosition().atY(level.getMaxY()), chunkPos, level.getRandom());
			}
		} else {
			chunk.setAttached(
				ChunkStash.TYPE,
				new ChunkStash(snapshot.side(), stash.spawnPending(), stash.sections(), List.copyOf(keptBlockEntities), List.copyOf(keptEntities),
					List.copyOf(keptPost), List.copyOf(keptTicks))
			);
		}
	}

	private static boolean bubbles(final BlockState below) {
		return below.is(BlockTags.ENABLES_BUBBLE_COLUMN_DRAG_DOWN) || below.is(BlockTags.ENABLES_BUBBLE_COLUMN_PUSH_UP);
	}

	/** True if the stash has a solid block at the very bottom of this column and the world has air or liquid there. */
	private static boolean floorMissing(final LevelChunk chunk, final ChunkStash stash, final int x, final int z) {
		for (ChunkStash.Section section : stash.sections()) {
			if (section.index() == 0) {
				BlockState stashed = section.states().get(x & 15, 0, z & 15);
				if (stashed.isAir() || stashed.getBlock() instanceof LiquidBlock) {
					return false;
				}
				BlockState existing = chunk.getBlockState(new BlockPos(x, chunk.getMinY(), z));
				return existing.isAir() || existing.getBlock() instanceof LiquidBlock;
			}
		}
		return false;
	}

	private Revealer() {
	}
}
