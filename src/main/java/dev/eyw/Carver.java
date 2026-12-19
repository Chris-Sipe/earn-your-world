package dev.eyw;

import java.util.function.Function;
import net.minecraft.world.ticks.SavedTick;
import net.minecraft.world.ticks.ProtoChunkTicks;
import java.util.LinkedHashSet;
import it.unimi.dsi.fastutil.shorts.ShortList;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Empties the locked columns of a freshly generated chunk and keeps the original terrain in a {@link ChunkStash}.
 *
 * <p>Runs at the start of the chunk's LIGHT step. By then every neighbour has finished placing features,
 * so nothing writes into this chunk afterwards, and its own light has not been propagated yet.
 */
public final class Carver {
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final Set<Heightmap.Types> FINAL_HEIGHTMAPS = EnumSet.of(
		Heightmap.Types.MOTION_BLOCKING, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Heightmap.Types.OCEAN_FLOOR, Heightmap.Types.WORLD_SURFACE
	);

	public static void carve(
		final ServerLevel level, final ThreadedLevelLightEngine lightEngine, final ChunkAccess access, final Function<ChunkPos, ChunkAccess> neighbours
	) {
		Runtime.Snapshot snapshot = Runtime.snapshot();
		if (snapshot == null || !(access instanceof ProtoChunk chunk) || access instanceof ImposterProtoChunk) {
			return;
		}

		Region region = Runtime.regionFor(level.dimension(), snapshot);
		ChunkPos chunkPos = chunk.getPos();
		if (region == null || chunk.hasAttached(ChunkStash.TYPE) || region.containsChunk(chunkPos)) {
			return;
		}

		Plants.apply(level, chunk, neighbours);

		int baseX = chunkPos.getMinBlockX();
		int baseZ = chunkPos.getMinBlockZ();
		boolean[] locked = new boolean[256];
		int unlockedColumns = 0;
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				boolean inside = region.contains(baseX + x, baseZ + z);
				locked[z << 4 | x] = !inside;
				if (inside) {
					unlockedColumns++;
				}
			}
		}

		List<ChunkStash.Section> stashed = new ArrayList<>();
		LevelChunkSection[] sections = chunk.getSections();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section.hasOnlyAir()) {
				continue;
			}

			stashed.add(new ChunkStash.Section(index, section.getStates().copy()));
			int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						if (!locked[z << 4 | x]) {
							continue;
						}
						BlockState state = section.getBlockState(x, y, z);
						if (state.isAir()) {
							continue;
						}
						if (PoiTypes.hasPoi(state)) {
							// Beds, bells and job sites were registered when the village was placed; a hidden village must not count as one.
							level.updatePOIOnBlockStateChange(pos.set(baseX + x, baseY + y, baseZ + z), state, AIR);
						}
						if (state.getLightEmission() > 0) {
							// Light from this block may already have been spread; removing it through the chunk retracts it.
							chunk.setBlockState(pos.set(baseX + x, baseY + y, baseZ + z), AIR, 0);
						} else {
							section.setBlockState(x, y, z, AIR, false);
						}
					}
				}
			}

			if (section.hasOnlyAir()) {
				lightEngine.updateSectionStatus(pos.set(baseX, baseY, baseZ), true);
			}
		}

		List<CompoundTag> blockEntities = new ArrayList<>();
		Set<BlockPos> blockEntityPositions = new HashSet<>(chunk.getBlockEntities().keySet());
		blockEntityPositions.addAll(chunk.getBlockEntityNbts().keySet());
		for (BlockPos bePos : blockEntityPositions) {
			if (!region.contains(bePos.getX(), bePos.getZ())) {
				CompoundTag tag = chunk.getBlockEntityNbtForSaving(bePos, level.registryAccess());
				if (tag != null) {
					blockEntities.add(tag);
				}
				chunk.removeBlockEntity(bePos);
			}
		}

		List<CompoundTag> entities = new ArrayList<>();
		for (Iterator<CompoundTag> it = chunk.getEntities().iterator(); it.hasNext(); ) {
			CompoundTag tag = it.next();
			ListTag entityPos = tag.getListOrEmpty("Pos");
			if (!region.contains(Mth.floor(entityPos.getDoubleOr(0, 0.0)), Mth.floor(entityPos.getDoubleOr(2, 0.0)))) {
				entities.add(tag);
				it.remove();
			}
		}

		// What the game would do to hidden blocks when the chunk is finished has to wait until they are revealed.
		List<Long> post = new ArrayList<>();
		ShortList[] marked = chunk.getPostProcessing();
		for (int index = 0; index < marked.length; index++) {
			if (marked[index] != null) {
				for (short packed : marked[index]) {
					BlockPos at = ProtoChunk.unpackOffsetCoordinates(packed, chunk.getSectionYFromSectionIndex(index), chunkPos);
					if (!region.contains(at.getX(), at.getZ())) {
						post.add(at.asLong());
					}
				}
			}
		}
		Set<Long> ticks = new LinkedHashSet<>();
		if (chunk.getBlockTicks() instanceof ProtoChunkTicks<?> blockTicks) {
			for (SavedTick<?> tick : blockTicks.scheduledTicks()) {
				if (!region.contains(tick.pos().getX(), tick.pos().getZ())) {
					ticks.add(tick.pos().asLong());
				}
			}
		}
		if (chunk.getFluidTicks() instanceof ProtoChunkTicks<?> fluidTicks) {
			for (SavedTick<?> tick : fluidTicks.scheduledTicks()) {
				if (!region.contains(tick.pos().getX(), tick.pos().getZ())) {
					ticks.add(tick.pos().asLong());
				}
			}
		}

		Heightmap.primeHeightmaps(chunk, FINAL_HEIGHTMAPS);
		chunk.initializeLightSources();
		chunk.setAttached(ChunkStash.TYPE, new ChunkStash(snapshot.side(), unlockedColumns < 128, List.copyOf(stashed), List.copyOf(blockEntities), List.copyOf(entities),
			List.copyOf(post), List.copyOf(ticks)));
	}

	private Carver() {
	}
}
