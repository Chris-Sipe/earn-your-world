package dev.eyw;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkShriekerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * The three things a world gets one of if it did not make its own, added to terrain before it is hidden.
 *
 * <p>A patch of deep dark does not always hold a shrieker (the only source of Darkness, and enough for Sneak 100) or a
 * catalyst (It Spreads), and a pillager outpost's cage usually holds an iron golem, not the allays two advancements
 * need. The first sculk patch generated without a shrieker or catalyst gets one, and the first caged outpost golem
 * becomes two allays, unless the world has already made its own. Called from {@link Carver}, so on generation threads;
 * what the world has is kept in a concurrent set and copied to {@link EywState} on the server thread.
 */
public final class Plants {
	public static final String SHRIEKER = "has_shrieker";
	public static final String CATALYST = "has_catalyst";
	public static final String ALLAY = "has_allay";
	/** Fewer sculk blocks than this is a stray vein, not a patch anybody would expect to find something in. */
	static final int PATCH = 12;
	private static final List<String> KINDS = List.of(SHRIEKER, CATALYST, ALLAY);

	private static final Set<String> seen = ConcurrentHashMap.newKeySet();

	/** From {@link Carver}, before the chunk's terrain is copied away. */
	static void apply(final ServerLevel level, final ProtoChunk chunk) {
		if (level.dimension() != Level.OVERWORLD || !Runtime.limiting()) {
			return;
		}
		plantSculk(chunk, seen);
		Structure outpost = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(BuiltinStructures.PILLAGER_OUTPOST);
		swapAllays(chunk.getEntities(), outpost != null && !chunk.getReferencesForStructure(outpost).isEmpty(), seen);
	}

	/** Gives a sculk patch a shrieker and a catalyst if this world has not got them yet. */
	public static void plantSculk(final ChunkAccess chunk, final Set<String> seen) {
		List<BlockPos> sculk = new ArrayList<>();
		List<BlockPos> open = new ArrayList<>();
		LevelChunkSection[] sections = chunk.getSections();
		int baseX = chunk.getPos().getMinBlockX();
		int baseZ = chunk.getPos().getMinBlockZ();
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(Blocks.SCULK) || state.is(Blocks.SCULK_SHRIEKER) || state.is(Blocks.SCULK_CATALYST))) {
				continue;
			}
			int baseY = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index));
			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						BlockState state = section.getBlockState(x, y, z);
						if (state.is(Blocks.SCULK_SHRIEKER) && state.getValue(SculkShriekerBlock.CAN_SUMMON)) {
							seen.add(SHRIEKER);
						} else if (state.is(Blocks.SCULK_CATALYST)) {
							seen.add(CATALYST);
						} else if (state.is(Blocks.SCULK)) {
							BlockPos pos = new BlockPos(baseX + x, baseY + y, baseZ + z);
							sculk.add(pos);
							if (chunk.getBlockState(pos.above()).isAir()) {
								open.add(pos);
							}
						}
					}
				}
			}
		}
		if (sculk.size() < PATCH || open.size() < 2) {
			return;
		}
		// The middle of the list is the middle of the patch, more or less; the two must not share a block.
		BlockPos shriekerFloor = open.get(open.size() / 2);
		if (seen.add(SHRIEKER)) {
			place(chunk, shriekerFloor.above(), Blocks.SCULK_SHRIEKER.defaultBlockState().setValue(SculkShriekerBlock.CAN_SUMMON, true));
		}
		if (seen.add(CATALYST)) {
			// The first open block is never the middle one, since there are at least two.
			place(chunk, open.getFirst(), Blocks.SCULK_CATALYST.defaultBlockState());
		}
	}

	/** The way world generation writes a block that has a block entity into an unfinished chunk. */
	private static void place(final ChunkAccess chunk, final BlockPos pos, final BlockState state) {
		chunk.setBlockState(pos, state, 0);
		CompoundTag tag = new CompoundTag();
		tag.putInt("x", pos.getX());
		tag.putInt("y", pos.getY());
		tag.putInt("z", pos.getZ());
		tag.putString("id", "DUMMY");
		chunk.setBlockEntityNbt(tag);
		chunk.markUnsaved();
	}

	/**
	 * Makes sure the world has two allays: the first caged iron golem of an outpost becomes two, and a cage the world
	 * made with a single allay gets a second, unless the world already has its pair.
	 */
	public static void swapAllays(final List<CompoundTag> entities, final boolean inOutpost, final Set<String> seen) {
		List<CompoundTag> natural = entities.stream().filter(tag -> tag.getStringOr("id", "").equals("minecraft:allay")).toList();
		if (!natural.isEmpty()) {
			if (seen.add(ALLAY) && natural.size() < 2) {
				ListTag at = natural.getFirst().getListOrEmpty("Pos");
				entities.add(allay(at.getDoubleOr(0, 0.0) + 0.4, at.getDoubleOr(1, 0.0), at.getDoubleOr(2, 0.0) + 0.4));
			}
			return;
		}
		if (!inOutpost || seen.contains(ALLAY)) {
			return;
		}
		for (int i = 0; i < entities.size(); i++) {
			CompoundTag golem = entities.get(i);
			if (golem.getStringOr("id", "").equals("minecraft:iron_golem") && seen.add(ALLAY)) {
				ListTag at = golem.getListOrEmpty("Pos");
				double x = at.getDoubleOr(0, 0.0);
				double y = at.getDoubleOr(1, 0.0);
				double z = at.getDoubleOr(2, 0.0);
				entities.set(i, allay(x - 0.3, y, z - 0.3));
				entities.add(allay(x + 0.3, y, z + 0.3));
				return;
			}
		}
	}

	private static CompoundTag allay(final double x, final double y, final double z) {
		CompoundTag tag = new CompoundTag();
		tag.putString("id", "minecraft:allay");
		ListTag pos = new ListTag();
		pos.add(DoubleTag.valueOf(x));
		pos.add(DoubleTag.valueOf(y));
		pos.add(DoubleTag.valueOf(z));
		tag.put("Pos", pos);
		tag.putBoolean("PersistenceRequired", true);
		return tag;
	}

	/** Server thread: what the saved world already has. */
	static void load(final EywState state) {
		seen.clear();
		if (state != null) {
			for (String kind : KINDS) {
				if (state.tipCounts(kind)[1] > 0) {
					seen.add(kind);
				}
			}
		}
	}

	/** Server thread, every tick: remembers what generation threads have found or added since. */
	static void tick(final MinecraftServer server) {
		if (seen.isEmpty()) {
			return;
		}
		EywState state = Runtime.state(server);
		if (state != null) {
			for (String kind : seen) {
				if (state.tipCounts(kind)[1] == 0) {
					state.setTip(kind, 1, 1);
				}
			}
		}
	}

	static void clear() {
		seen.clear();
	}

	private Plants() {
	}
}
