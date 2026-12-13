package dev.eyw;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Clears water and lava that poured over the edge before the edge held liquid ({@code FlowingFluidMixin}). Such a
 * spill never drains by itself: the liquid inside still feeds it, and nothing tells it to look again. Each chunk is
 * swept once when it loads. Only flowing liquid outside the unlocked square goes; a source out there was placed by
 * somebody and stays.
 */
public final class EdgeLiquid {
	private static final int CHUNKS_PER_TICK = 4;
	private static final Map<ResourceKey<Level>, LongOpenHashSet> PENDING = new HashMap<>();

	public static void onChunkLoad(final ServerLevel level, final LevelChunk chunk) {
		if (Runtime.limiting()) {
			PENDING.computeIfAbsent(level.dimension(), key -> new LongOpenHashSet()).add(chunk.getPos().pack());
		}
	}

	public static void tick(final ServerLevel level) {
		LongOpenHashSet pending = PENDING.get(level.dimension());
		if (pending == null || pending.isEmpty()) {
			return;
		}
		LongIterator it = pending.iterator();
		for (int done = 0; done < CHUNKS_PER_TICK && it.hasNext(); done++) {
			long packed = it.nextLong();
			it.remove();
			LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(packed), ChunkPos.getZ(packed));
			if (chunk != null) {
				drain(level, chunk);
			}
		}
	}

	public static void clear() {
		PENDING.clear();
	}

	/** Removes flowing liquid from this chunk's columns outside the unlocked square. Returns how many blocks went. */
	public static int drain(final ServerLevel level, final LevelChunk chunk) {
		Runtime.Snapshot snapshot = Runtime.snapshot();
		if (snapshot == null || snapshot.open()) {
			return 0;
		}
		Region region = Runtime.regionFor(level.dimension(), snapshot);
		ChunkPos chunkPos = chunk.getPos();
		if (region == null || region.containsChunk(chunkPos)) {
			return 0;
		}
		int baseX = chunkPos.getMinBlockX();
		int baseZ = chunkPos.getMinBlockZ();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		LevelChunkSection[] sections = chunk.getSections();
		int removed = 0;
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			// Outside the square nearly everything is empty, so this is where almost every chunk stops.
			if (section == null || section.hasOnlyAir()) {
				continue;
			}
			int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					if (region.contains(baseX + x, baseZ + z)) {
						continue;
					}
					for (int y = 0; y < 16; y++) {
						BlockState state = section.getBlockState(x, y, z);
						if (state.getBlock() instanceof LiquidBlock && !state.getFluidState().isSource()) {
							// No neighbour updates: the liquid inside must not be woken just to be told no again.
							level.setBlock(pos.set(baseX + x, baseY + y, baseZ + z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
							removed++;
						}
					}
				}
			}
		}
		return removed;
	}

	private EdgeLiquid() {
	}
}
