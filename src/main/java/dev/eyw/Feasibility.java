package dev.eyw;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Pair;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SculkShriekerBlock;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import org.jspecify.annotations.Nullable;

/**
 * Works out which advancements a world can reach, given where its centre is.
 *
 * <p>Every advancement has a list of things it needs from the world (requirements.json). Each need is turned into
 * the smallest world size that contains it: ores and fluids by counting the real hidden blocks near the centre,
 * structures and biomes by asking the generator. Then the run is played forward: earn everything the current size
 * allows, grow by the blocks those award, repeat. Growing never removes anything, so this greedy pass is exact for
 * the needs it knows about. Anything further out than the size reached with every advancement earned can never appear.
 *
 * <p>Server thread only. A full analysis generates the chunks near the centre as far as FEATURES and takes a few seconds.
 */
public final class Feasibility {
	public static final int UNREACHABLE = Integer.MAX_VALUE;
	/** Structure searches return where a structure starts; the part a player needs can be this far from it. */
	private static final int STRUCTURE_MARGIN = 16;
	/** How far a structure's suspicious blocks can lie from the chunk it starts in. */
	private static final int BRUSH_MARGIN = 96;
	private static final int BIOME_STEP = 32;
	private static final int[] OVERWORLD_BIOME_HEIGHTS = {-40, 0, 64, 140};
	private static final int[] NETHER_BIOME_HEIGHTS = {64};
	/** How many chunks of deep dark are generated at most when looking for a sculk patch. */
	private static final int SCULK_CHUNKS = 48;
	/**
	 * Biomes that are only useful with some room in them (their mobs or features do not turn up in a sliver), by the
	 * group they count in. One sample point is not enough for these: the three next to it must be in the same group,
	 * which makes the patch at least {@link #BIOME_STEP} blocks across.
	 */
	private static final Map<String, String> ROOMY_BIOMES = Map.ofEntries(
		Map.entry("deep_dark", "deep_dark"), Map.entry("lush_caves", "lush_caves"), Map.entry("mushroom_fields", "mushroom_fields"),
		Map.entry("jungle", "jungle"), Map.entry("bamboo_jungle", "jungle"),
		Map.entry("ocean", "ocean"), Map.entry("deep_ocean", "ocean"), Map.entry("lukewarm_ocean", "ocean"),
		Map.entry("deep_lukewarm_ocean", "ocean"), Map.entry("warm_ocean", "ocean")
	);

	/** The world size at which something becomes available, and what decided it. */
	public record Need(int side, String why) {
		static final Need NONE = new Need(0, "");
	}

	public record Entry(Identifier id, int points, Need need, int earnedAtSide) {
		public boolean reachable() {
			return this.earnedAtSide != UNREACHABLE;
		}
	}

	public record Report(int centerX, int centerZ, int maxSide, int finalSide, List<Entry> entries, List<Identifier> unchecked) {
		public long reachableCount() {
			return this.entries.stream().filter(Entry::reachable).count();
		}

		public @Nullable Entry entry(final String path) {
			return this.entries.stream().filter(e -> e.id().getPath().equals(path)).findFirst().orElse(null);
		}
	}

	/**
	 * Biome samples shared between analyses of nearby centres, keyed by dimension and grid position.
	 * Comparing candidate centres would otherwise sample the same ground once per candidate.
	 */
	public static final class Shared {
		private final Map<Boolean, Map<Long, Holder<Biome>[]>> biomes = new HashMap<>();
	}

	private final MinecraftServer server;
	private final Shared shared;
	private final boolean countBlocks;
	private final ServerLevel overworld;
	private final WorldProbe probe;
	private final int centerX;
	private final int centerZ;
	private final int maxSide;
	private final JsonObject defs;
	private final JsonObject table;
	private final Map<String, Need> memo = new HashMap<>();
	private final List<String> resolving = new ArrayList<>();
	private final List<String> problems = new ArrayList<>();
	private final Map<Boolean, Map<Holder<Biome>, Integer>> biomeSides = new HashMap<>();
	private @Nullable Map<Block, int[]> blockHistograms;
	private final Map<String, BrushScan> brushScans = new HashMap<>();
	private int blockScanSide;

	private Feasibility(final MinecraftServer server, final int centerX, final int centerZ, final int maxSide, final Shared shared, final boolean countBlocks, final @Nullable WorldProbe probe) {
		this.server = server;
		this.shared = shared;
		this.countBlocks = countBlocks;
		this.overworld = server.overworld();
		this.probe = probe != null ? probe : new WorldProbe.Live(server);
		this.centerX = centerX;
		this.centerZ = centerZ;
		this.maxSide = maxSide;
		JsonObject root = readTable();
		this.defs = root.getAsJsonObject("defs");
		this.table = root.getAsJsonObject("advancements");
	}

	public static Report analyse(final MinecraftServer server, final int centerX, final int centerZ) {
		return analyse(server, centerX, centerZ, new Shared(), true);
	}

	/**
	 * @param countBlocks when false, ores and fluids are taken as present and no chunks are generated. That is the
	 *                    quick form used to compare candidate centres, where only structures and biomes differ much.
	 */
	public static Report analyse(final MinecraftServer server, final int centerX, final int centerZ, final Shared shared, final boolean countBlocks) {
		return analyse(server, centerX, centerZ, shared, countBlocks, null);
	}

	/** @param probe where structures and biomes are looked up; null for the running world. A probe for another seed cannot count blocks. */
	public static Report analyse(
		final MinecraftServer server, final int centerX, final int centerZ, final Shared shared, final boolean countBlocks, final @Nullable WorldProbe probe
	) {
		EywConfig config = EywConfig.get();
		List<AdvancementHolder> shown = new ArrayList<>();
		int totalPoints = 0;
		for (AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
			DisplayInfo display = holder.value().display().orElse(null);
			// The ending's own advancement is not part of the run. (The Nether one stays in: its points decide how large
			// the world could ever get, and the shipped seeds were checked with it.)
			if (display != null && !holder.id().equals(Homecoming.ADVANCEMENT)) {
				shown.add(holder);
				totalPoints += Progress.blocksFor(display);
			}
		}
		shown.sort(Comparator.comparing(h -> h.id().toString()));
		int maxSide = config.sideFor(totalPoints);
		Feasibility f = new Feasibility(server, centerX, centerZ, maxSide, shared, countBlocks, probe);

		List<Identifier> unchecked = new ArrayList<>();
		List<Identifier> ids = new ArrayList<>();
		List<Integer> points = new ArrayList<>();
		List<Need> needs = new ArrayList<>();
		for (AdvancementHolder holder : shown) {
			Identifier id = holder.id();
			JsonElement listed = id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? f.table.get(id.getPath()) : null;
			Need need;
			if (listed == null) {
				unchecked.add(id);
				need = Need.NONE;
			} else {
				need = f.all(listed.getAsJsonArray(), holder);
			}
			ids.add(id);
			points.add(Progress.blocksFor(holder.value().display().orElseThrow()));
			needs.add(need);
		}

		// Play the run forward: whatever the current size allows is earned, and the world grows by what that awards.
		int[] earnedAt = new int[ids.size()];
		java.util.Arrays.fill(earnedAt, UNREACHABLE);
		int earnedPoints = 0;
		int side = config.sideFor(0);
		boolean progressed = true;
		while (progressed) {
			progressed = false;
			for (int i = 0; i < ids.size(); i++) {
				if (earnedAt[i] == UNREACHABLE && needs.get(i).side() <= side) {
					earnedAt[i] = side;
					earnedPoints += points.get(i);
					progressed = true;
				}
			}
			side = config.sideFor(earnedPoints);
		}

		List<Entry> entries = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			entries.add(new Entry(ids.get(i), points.get(i), needs.get(i), earnedAt[i]));
		}
		for (String problem : f.problems) {
			EarnYourWorld.LOGGER.warn("Feasibility table: {}", problem);
		}
		return new Report(centerX, centerZ, maxSide, side, entries, unchecked);
	}

	/** Entries in requirements.json that name something this game version does not have. Empty when the table is sound. */
	public static List<String> validate(final MinecraftServer server) {
		Feasibility f = new Feasibility(server, 0, 0, 1, new Shared(), false, null);
		for (String path : f.table.keySet()) {
			AdvancementHolder holder = server.getAdvancements().get(Identifier.withDefaultNamespace(path));
			if (holder == null) {
				f.problems.add("no advancement " + path);
			} else {
				f.checkNames(f.table.getAsJsonArray(path));
			}
		}
		for (String name : f.defs.keySet()) {
			f.checkNames(f.defs.getAsJsonArray(name));
		}
		return f.problems;
	}

	private void checkNames(final JsonArray items) {
		for (JsonElement item : items) {
			for (String option : item.getAsString().split("\\|")) {
				String[] parts = option.split(":", 2);
				switch (parts[0]) {
					case "side", "advancement_biomes", "sculk" -> {
					}
					case "block" -> this.blocks(parts[1].substring(0, parts[1].lastIndexOf(':')));
					case "piece" -> this.holders(Registries.STRUCTURE, parts[1].substring(0, parts[1].lastIndexOf(':')));
					case "structure" -> this.holders(Registries.STRUCTURE, parts[1]);
					case "nether_structure" -> this.holders(Registries.STRUCTURE, parts[1]);
					case "brush_loot" -> {
						String[] loot = parts[1].split(":");
						if (loot.length != 5) {
							this.problems.add("brush_loot needs structure, item and count: '" + option + "'");
						} else {
							this.holders(Registries.STRUCTURE, loot[0] + ":" + loot[1]);
							if (BuiltInRegistries.ITEM.get(Identifier.fromNamespaceAndPath(loot[2], loot[3])).isEmpty()) {
								this.problems.add("no item " + loot[2] + ":" + loot[3]);
							}
						}
					}
					case "biome", "nether_biome" -> this.holders(Registries.BIOME, parts[1]);
					default -> {
						if (!this.defs.has(option)) {
							this.problems.add("unknown requirement '" + option + "'");
						}
					}
				}
			}
		}
	}

	/** Every item in the list must be available; the result is the one that arrives last. */
	private Need all(final JsonArray items, final @Nullable AdvancementHolder holder) {
		Need worst = Need.NONE;
		for (JsonElement item : items) {
			Need need = this.any(item.getAsString(), holder);
			if (need.side() > worst.side()) {
				worst = need;
			}
		}
		return worst;
	}

	/** Alternatives separated by |; the result is the one that arrives first. */
	private Need any(final String item, final @Nullable AdvancementHolder holder) {
		Need best = null;
		for (String option : item.split("\\|")) {
			Need need = this.one(option, holder);
			if (best == null || need.side() < best.side()) {
				best = need;
			}
		}
		return best == null ? Need.NONE : best;
	}

	private Need one(final String option, final @Nullable AdvancementHolder holder) {
		if (option.equals("advancement_biomes")) {
			return this.advancementBiomes(holder);
		}
		Need known = this.memo.get(option);
		if (known != null) {
			return known;
		}
		String[] parts = option.split(":", 2);
		Need need = switch (parts[0]) {
			case "side" -> this.limit(Integer.parseInt(parts[1]), "a world " + parts[1] + " blocks wide");
			case "block" -> {
				int split = parts[1].lastIndexOf(':');
				yield this.block(parts[1].substring(0, split), Integer.parseInt(parts[1].substring(split + 1)));
			}
			case "structure" -> this.structure(false, this.centerX, this.centerZ, parts[1]);
			case "nether_structure" -> !this.probe.hasNether()
				? Need.NONE
				: this.structure(true, Math.floorDiv(this.centerX, 8), Math.floorDiv(this.centerZ, 8), parts[1]);
			case "biome" -> this.biome(false, parts[1]);
			case "nether_biome" -> !this.probe.hasNether() ? Need.NONE : this.biome(true, parts[1]);
			case "sculk" -> this.sculkPatch();
			case "piece" -> {
				int split = parts[1].lastIndexOf(':');
				yield this.piece(parts[1].substring(0, split), parts[1].substring(split + 1));
			}
			case "brush_loot" -> {
				String[] loot = parts[1].split(":");
				yield this.brushLoot(loot[0] + ":" + loot[1], Identifier.fromNamespaceAndPath(loot[2], loot[3]), Integer.parseInt(loot[4]));
			}
			default -> {
				if (!this.defs.has(option) || this.resolving.contains(option)) {
					this.problems.add("unknown or circular requirement '" + option + "'");
					yield Need.NONE;
				}
				this.resolving.add(option);
				Need inner = this.all(this.defs.getAsJsonArray(option), holder);
				this.resolving.remove(option);
				yield inner;
			}
		};
		this.memo.put(option, need);
		return need;
	}

	private Need limit(final int side, final String what) {
		return side > this.maxSide ? new Need(UNREACHABLE, what + " (the world tops out at " + this.maxSide + ")") : new Need(side, what);
	}

	// ---- blocks ----

	private Need block(final String spec, final int count) {
		if (!this.countBlocks) {
			return Need.NONE;
		}
		if (this.blockHistograms == null) {
			this.scanBlocks();
		}
		int[] total = new int[this.blockScanSide + 1];
		for (Block block : this.blocks(spec)) {
			int[] histogram = this.blockHistograms.get(block);
			if (histogram != null) {
				for (int i = 0; i < total.length; i++) {
					total[i] += histogram[i];
				}
			}
		}
		String what = count + "x " + spec.replace("#minecraft:", "").replace("minecraft:", "");
		int seen = 0;
		for (int side = 1; side < total.length; side++) {
			seen += total[side];
			if (seen >= count) {
				return new Need(side, what);
			}
		}
		// Past the scanned area the count is not known. Common ores do turn up eventually, so this is a guess, and says so.
		return this.limit(this.blockScanSide + 1, what + " (only " + seen + " within " + this.blockScanSide / 2 + " blocks of the centre; assumed further out)");
	}

	private List<Block> blocks(final String spec) {
		List<Block> out = new ArrayList<>();
		if (spec.startsWith("#")) {
			Optional<HolderSet.Named<Block>> tag = BuiltInRegistries.BLOCK.get(TagKey.create(Registries.BLOCK, Identifier.parse(spec.substring(1))));
			tag.ifPresent(set -> set.forEach(holder -> out.add(holder.value())));
		} else {
			BuiltInRegistries.BLOCK.get(Identifier.parse(spec)).ifPresent(holder -> out.add(holder.value()));
		}
		if (out.isEmpty()) {
			this.problems.add("no block matches '" + spec + "'");
		}
		return out;
	}

	/** Counts every block of the original terrain around the centre, bucketed by the world size that first includes it. */
	private void scanBlocks() {
		int radius = EywConfig.get().feasibilityScanChunks;
		int centerChunkX = this.centerX >> 4;
		int centerChunkZ = this.centerZ >> 4;
		// Only sizes that lie wholly inside the scanned chunks can be answered.
		this.blockScanSide = radius * 32;
		Map<Block, int[]> histograms = new IdentityHashMap<>();
		for (int cz = centerChunkZ - radius; cz <= centerChunkZ + radius; cz++) {
			for (int cx = centerChunkX - radius; cx <= centerChunkX + radius; cx++) {
				ChunkAccess chunk = this.overworld.getChunkSource().getChunk(cx, cz, ChunkStatus.FEATURES, true);
				if (chunk == null) {
					continue;
				}
				// A carved chunk keeps its original terrain in the stash; the live sections only hold what has been revealed.
				ChunkStash stash = chunk.getAttached(ChunkStash.TYPE);
				if (stash != null) {
					for (ChunkStash.Section section : stash.sections()) {
						this.countSection(histograms, section.states(), cx, cz);
					}
				} else {
					for (LevelChunkSection section : chunk.getSections()) {
						if (!section.hasOnlyAir()) {
							this.countSection(histograms, section.getStates(), cx, cz);
						}
					}
				}
			}
		}
		this.blockHistograms = histograms;
	}

	private void countSection(final Map<Block, int[]> histograms, final PalettedContainer<BlockState> states, final int chunkX, final int chunkZ) {
		for (int lz = 0; lz < 16; lz++) {
			for (int lx = 0; lx < 16; lx++) {
				int side = sideFor((chunkX << 4) + lx - this.centerX, (chunkZ << 4) + lz - this.centerZ);
				if (side > this.blockScanSide) {
					continue;
				}
				for (int ly = 0; ly < 16; ly++) {
					BlockState state = states.get(lx, ly, lz);
					if (!state.isAir()) {
						histograms.computeIfAbsent(state.getBlock(), b -> new int[this.blockScanSide + 1])[side]++;
					}
				}
			}
		}
	}

	// ---- structures ----

	private Need structure(final boolean inNether, final int cx, final int cz, final String spec) {
		String what = spec.replace("#minecraft:", "").replace("minecraft:", "").replace('_', ' ') + (inNether ? " (Nether)" : "");
		HolderSet<Structure> wanted = this.holderSet(Registries.STRUCTURE, spec);
		if (wanted == null) {
			return new Need(UNREACHABLE, what + " (not in this game version)");
		}
		// The radius is in placement grid cells: 30-odd chunks for a village, a single chunk for buried treasure or a mineshaft.
		int cells = Math.max(2, this.maxSide / 2 / (this.spacing(inNether, wanted) * 16) + 2);
		BlockPos pos = this.probe.nearestStructure(inNether, wanted, cx, cz, cells);
		if (pos == null) {
			return new Need(UNREACHABLE, what + " (none in range)");
		}
		int dx = pos.getX() - cx;
		int dz = pos.getZ() - cz;
		int side = sideFor(dx + Integer.signum(dx) * STRUCTURE_MARGIN, dz + Integer.signum(dz) * STRUCTURE_MARGIN);
		int distance = Math.max(Math.abs(dx), Math.abs(dz));
		return this.limit(side, what + " " + distance + " blocks from the centre");
	}

	/** The smallest placement grid among the structure sets that can produce one of these, in chunks. */
	private int spacing(final boolean inNether, final HolderSet<Structure> wanted) {
		ServerLevel level = inNether ? this.server.getLevel(Level.NETHER) : this.overworld;
		int best = Integer.MAX_VALUE;
		if (level != null) {
			for (Holder<StructureSet> set : level.getChunkSource().getGeneratorState().possibleStructureSets()) {
				if (set.value().structures().stream().anyMatch(entry -> wanted.contains(entry.structure()))) {
					best = Math.min(best, set.value().placement() instanceof RandomSpreadStructurePlacement spread ? spread.spacing() : 12);
				}
			}
		}
		return best == Integer.MAX_VALUE ? 12 : Math.max(1, best);
	}

	/** Chunks within reach where one of these structures may start, nearest first. Only grid-placed structures. */
	private List<ChunkPos> candidates(final List<Holder<Structure>> wanted) {
		List<ChunkPos> out = new ArrayList<>();
		int reach = this.maxSide / 2;
		ChunkGeneratorStructureState state = this.overworld.getChunkSource().getGeneratorState();
		for (Holder<StructureSet> set : state.possibleStructureSets()) {
			if (set.value().structures().stream().anyMatch(entry -> wanted.contains(entry.structure()))
				&& set.value().placement() instanceof RandomSpreadStructurePlacement spread) {
				int spacing = spread.spacing();
				int cells = reach / (spacing * 16) + 1;
				int cellX = Math.floorDiv(this.centerX >> 4, spacing);
				int cellZ = Math.floorDiv(this.centerZ >> 4, spacing);
				for (int dz = -cells; dz <= cells; dz++) {
					for (int dx = -cells; dx <= cells; dx++) {
						ChunkPos chunk = spread.getPotentialStructureChunk(state.getLevelSeed(), (cellX + dx) * spacing, (cellZ + dz) * spacing);
						if (this.chunkDistance(chunk) <= reach + BRUSH_MARGIN) {
							out.add(chunk);
						}
					}
				}
			}
		}
		out.sort(Comparator.comparingInt(this::chunkDistance));
		return out;
	}

	private int chunkDistance(final ChunkPos chunk) {
		return Math.max(Math.abs(chunk.getMiddleBlockX() - this.centerX), Math.abs(chunk.getMiddleBlockZ() - this.centerZ));
	}

	// ---- one piece of a structure ----

	/**
	 * A structure built from optional parts does not always have the part that matters: an outpost only sometimes has a
	 * cage. The structures in reach are laid out (not built) and their parts looked through.
	 */
	private Need piece(final String structureSpec, final String part) {
		if (!this.countBlocks || !(this.probe instanceof WorldProbe.Live)) {
			return this.structure(false, this.centerX, this.centerZ, structureSpec);
		}
		String what = structureSpec.replace("minecraft:", "").replace('_', ' ') + " with a " + part;
		List<Holder<Structure>> wanted = this.holders(Registries.STRUCTURE, structureSpec);
		int best = UNREACHABLE;
		int structures = 0;
		for (ChunkPos candidate : this.candidates(wanted)) {
			if (best != UNREACHABLE && 2 * (this.chunkDistance(candidate) - BRUSH_MARGIN) > best) {
				break;
			}
			ChunkAccess startChunk = this.overworld.getChunkSource().getChunk(candidate.x(), candidate.z(), ChunkStatus.STRUCTURE_STARTS, true);
			if (startChunk == null) {
				continue;
			}
			for (Holder<Structure> structure : wanted) {
				StructureStart start = startChunk.getStartForStructure(structure.value());
				if (start == null || !start.isValid()) {
					continue;
				}
				structures++;
				for (StructurePiece piece : start.getPieces()) {
					if (piece instanceof PoolElementStructurePiece pool && pool.getElement().toString().contains(part)) {
						BlockPos middle = piece.getBoundingBox().getCenter();
						best = Math.min(best, sideFor(middle.getX() - this.centerX, middle.getZ() - this.centerZ));
					}
				}
			}
		}
		if (best == UNREACHABLE) {
			return new Need(UNREACHABLE, what + " (none among the " + structures + " in range)");
		}
		return this.limit(best, what + ", " + best / 2 + " blocks from the centre");
	}

	// ---- sculk ----

	/**
	 * Deep dark on the biome map is not yet a place with a shrieker and a catalyst in it. A patch of sculk is: where
	 * the world made none of its own, {@link Plants} puts one of each on the first patch. So the deep dark in reach is
	 * generated, nearest first, until a chunk holds a patch.
	 */
	private Need sculkPatch() {
		if (!this.countBlocks || !(this.probe instanceof WorldProbe.Live)) {
			return this.biome(false, "minecraft:deep_dark");
		}
		Holder<Biome> deepDark = this.holders(Registries.BIOME, "minecraft:deep_dark").stream().findFirst().orElse(null);
		int reach = this.maxSide / 2;
		Map<Long, Holder<Biome>[]> cache = this.shared.biomes.computeIfAbsent(false, k -> new HashMap<>());
		List<ChunkPos> chunks = new ArrayList<>();
		for (int gz = Math.floorDiv(this.centerZ - reach, BIOME_STEP); gz <= Math.floorDiv(this.centerZ + reach, BIOME_STEP); gz++) {
			for (int gx = Math.floorDiv(this.centerX - reach, BIOME_STEP); gx <= Math.floorDiv(this.centerX + reach, BIOME_STEP); gx++) {
				// The first sample height is the deep one.
				if (this.column(false, cache, gx, gz)[0].equals(deepDark)) {
					chunks.add(new ChunkPos((gx * BIOME_STEP) >> 4, (gz * BIOME_STEP) >> 4));
				}
			}
		}
		if (chunks.isEmpty()) {
			return new Need(UNREACHABLE, "a sculk patch (no deep dark in range)");
		}
		chunks.sort(Comparator.comparingInt(this::chunkDistance));
		int looked = 0;
		for (ChunkPos pos : chunks) {
			if (looked++ >= SCULK_CHUNKS) {
				break;
			}
			ChunkAccess chunk = this.overworld.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FEATURES, true);
			if (chunk == null) {
				continue;
			}
			int[] found = new int[3];
			ChunkStash stash = chunk.getAttached(ChunkStash.TYPE);
			if (stash != null) {
				for (ChunkStash.Section section : stash.sections()) {
					countSculk(section.states(), found);
				}
			} else {
				for (LevelChunkSection section : chunk.getSections()) {
					if (!section.hasOnlyAir()) {
						countSculk(section.getStates(), found);
					}
				}
			}
			if (found[0] >= Plants.PATCH || (found[1] > 0 && found[2] > 0)) {
				int side = sideFor(pos.getMiddleBlockX() - this.centerX, pos.getMiddleBlockZ() - this.centerZ);
				return this.limit(side, "a sculk patch " + side / 2 + " blocks from the centre");
			}
		}
		return new Need(UNREACHABLE, "a sculk patch (none in the " + Math.min(looked, chunks.size()) + " chunks of deep dark looked at)");
	}

	/** Adds to {sculk, shriekers that can summon, catalysts}. */
	private static void countSculk(final PalettedContainer<BlockState> states, final int[] found) {
		states.count((state, count) -> {
			if (state.is(Blocks.SCULK)) {
				found[0] += count;
			} else if (state.is(Blocks.SCULK_SHRIEKER) && state.getValue(SculkShriekerBlock.CAN_SUMMON)) {
				found[1] += count;
			} else if (state.is(Blocks.SCULK_CATALYST)) {
				found[2] += count;
			}
		});
	}

	// ---- loot hidden in suspicious sand and gravel ----

	/**
	 * A structure being in reach does not mean its loot is: a warm ocean ruin has a few suspicious sand blocks and each
	 * holds a sniffer egg one time in fifteen. What each block holds was fixed when the world was made, so the ruins in
	 * reach are generated, nearest first, and every suspicious block in them is rolled. Where {@link Tips} promises
	 * the item by every Nth block brushed, enough blocks of the right kind do as well as lucky ones.
	 */
	private Need brushLoot(final String structureSpec, final Identifier item, final int count) {
		if (!this.countBlocks || !(this.probe instanceof WorldProbe.Live)) {
			// The quick form compares centres without generating anything; the structure stands in for its loot.
			return this.structure(false, this.centerX, this.centerZ, structureSpec);
		}
		String what = count + "x " + item.getPath().replace('_', ' ') + " in " + structureSpec.replace("minecraft:", "").replace('_', ' ');
		BrushScan scan = this.brushScans.computeIfAbsent(structureSpec + " " + item, k -> new BrushScan(structureSpec, item));
		long started = System.nanoTime();
		int side = scan.sideOf(count);
		EarnYourWorld.LOGGER.info("Looked for {}: {} found in {} structure(s), {} chunk(s) read, {} ms",
			what, scan.sides.size(), scan.structures, scan.scannedChunks.size(), (System.nanoTime() - started) / 1_000_000L);
		if (side == UNREACHABLE) {
			return new Need(UNREACHABLE, what + " (only " + scan.sides.size() + " in the " + scan.structures + " in range)");
		}
		return this.limit(side, what + ", " + side / 2 + " blocks from the centre");
	}

	/** The suspicious blocks holding one item, found by working outwards through one kind of structure. */
	private final class BrushScan {
		private final List<Holder<Structure>> wanted;
		private final Identifier item;
		/** Chunks where one of the structures may start, nearest first. */
		private final List<ChunkPos> candidates;
		private final Set<Long> scannedChunks = new HashSet<>();
		/** The world size at which each block found so far comes into reach, ascending. */
		final List<Integer> sides = new ArrayList<>();
		/** The same for every block that a tip counts towards this item, whatever it holds. */
		private final List<Integer> hosts = new ArrayList<>();
		/** How many such blocks it takes per item, or 0 when nothing is promised. */
		private int every;
		int structures;
		private int next;

		BrushScan(final String structureSpec, final Identifier item) {
			this.wanted = Feasibility.this.holders(Registries.STRUCTURE, structureSpec);
			this.item = item;
			this.candidates = Feasibility.this.candidates(this.wanted);
		}

		private int distance(final ChunkPos chunk) {
			return Feasibility.this.chunkDistance(chunk);
		}

		/** The size that holds this many so far, by luck or by promise, whichever comes first. */
		private int have(final int count) {
			int lucky = this.sides.size() >= count ? this.sides.get(count - 1) : UNREACHABLE;
			int promised = this.every > 0 && this.hosts.size() >= this.every * count ? this.hosts.get(this.every * count - 1) : UNREACHABLE;
			return Math.min(lucky, promised);
		}

		/** The world size that holds this many, or UNREACHABLE. Looks no further than it has to. */
		int sideOf(final int count) {
			while (this.next < this.candidates.size()) {
				ChunkPos candidate = this.candidates.get(this.next);
				// Nothing in a structure further out than this can come into reach before the ones already found.
				int have = this.have(count);
				if (have != UNREACHABLE && 2 * (this.distance(candidate) - BRUSH_MARGIN) > have) {
					break;
				}
				this.next++;
				this.scan(candidate);
			}
			return this.have(count);
		}

		private void scan(final ChunkPos candidate) {
			ServerLevel level = Feasibility.this.overworld;
			ChunkAccess startChunk = level.getChunkSource().getChunk(candidate.x(), candidate.z(), ChunkStatus.STRUCTURE_STARTS, true);
			if (startChunk == null) {
				return;
			}
			for (Holder<Structure> structure : this.wanted) {
				StructureStart start = startChunk.getStartForStructure(structure.value());
				if (start == null || !start.isValid()) {
					continue;
				}
				this.structures++;
				BoundingBox box = start.getBoundingBox();
				for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
					for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
						if (this.scannedChunks.add(ChunkPos.pack(cx, cz))) {
							this.scanChunk(level, cx, cz);
						}
					}
				}
			}
			this.sides.sort(Comparator.naturalOrder());
			this.hosts.sort(Comparator.naturalOrder());
		}

		private void scanChunk(final ServerLevel level, final int cx, final int cz) {
			ChunkAccess chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FEATURES, true);
			if (chunk == null) {
				return;
			}
			List<CompoundTag> tags = new ArrayList<>();
			// Hidden terrain keeps its block entities in the stash; revealed or never-carved terrain has them in the chunk.
			ChunkStash stash = chunk.getAttached(ChunkStash.TYPE);
			if (stash != null) {
				tags.addAll(stash.blockEntities());
			}
			for (BlockPos pos : chunk.getBlockEntitiesPos()) {
				CompoundTag tag = chunk.getBlockEntityNbtForSaving(pos, level.registryAccess());
				if (tag != null) {
					tags.add(tag);
				}
			}
			for (CompoundTag tag : tags) {
				Identifier table = Identifier.tryParse(tag.getStringOr("LootTable", ""));
				long seed = tag.getLongOr("LootTableSeed", 0L);
				// Without a seed the roll happens when the block is brushed, so nothing is promised.
				if (table == null || seed == 0L || !tag.getStringOr("id", "").equals("minecraft:brushable_block")) {
					continue;
				}
				int side = sideFor(tag.getIntOr("x", 0) - Feasibility.this.centerX, tag.getIntOr("z", 0) - Feasibility.this.centerZ);
				Tips.Tip tip = table.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? Tips.promising(this.item, table.getPath()) : null;
				if (tip != null) {
					this.every = tip.every();
					this.hosts.add(side);
				}
				LootTable loot = level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE, table));
				LootParams params = new LootParams.Builder(level).create(LootContextParamSets.EMPTY);
				for (ItemStack stack : loot.getRandomItems(params, seed)) {
					if (BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(this.item)) {
						this.sides.add(side);
					}
				}
			}
		}
	}

	// ---- biomes ----

	private Need biome(final boolean inNether, final String spec) {
		String what = spec.replace("#minecraft:is_", "").replace("#minecraft:", "").replace("minecraft:", "").replace('_', ' ') + " biome" + (inNether ? " (Nether)" : "");
		List<Holder<Biome>> wanted = this.holders(Registries.BIOME, spec);
		Map<Holder<Biome>, Integer> sides = this.biomeSides.computeIfAbsent(inNether, this::sampleBiomes);
		int best = UNREACHABLE;
		for (Holder<Biome> biome : wanted) {
			best = Math.min(best, sides.getOrDefault(biome, UNREACHABLE));
		}
		return best == UNREACHABLE ? new Need(UNREACHABLE, what + " (none in range)") : this.limit(best, what + " " + best / 2 + " blocks from the centre");
	}

	private Need advancementBiomes(final @Nullable AdvancementHolder holder) {
		if (holder == null) {
			return Need.NONE;
		}
		Registry<Biome> registry = this.server.registryAccess().lookupOrThrow(Registries.BIOME);
		TagKey<Biome> netherTag = TagKey.create(Registries.BIOME, Identifier.withDefaultNamespace("is_nether"));
		Need worst = Need.NONE;
		for (String criterion : holder.value().criteria().keySet()) {
			Identifier id = Identifier.tryParse(criterion);
			Optional<Holder.Reference<Biome>> biome = id == null ? Optional.empty() : registry.get(id);
			if (biome.isEmpty()) {
				continue;
			}
			boolean inNether = biome.get().is(netherTag);
			Need need = inNether && !this.probe.hasNether() ? Need.NONE : this.any((inNether ? "nether_biome:" : "biome:") + id, null);
			if (need.side() > worst.side()) {
				worst = need;
			}
		}
		return worst;
	}

	/** The world size at which each biome first appears, from the generator's biome layout. No chunks are generated. */
	private Map<Holder<Biome>, Integer> sampleBiomes(final boolean inNether) {
		int cx = inNether ? Math.floorDiv(this.centerX, 8) : this.centerX;
		int cz = inNether ? Math.floorDiv(this.centerZ, 8) : this.centerZ;
		int reach = this.maxSide / 2 + BIOME_STEP;
		int[] heights = inNether ? NETHER_BIOME_HEIGHTS : OVERWORLD_BIOME_HEIGHTS;
		Map<Long, Holder<Biome>[]> cache = this.shared.biomes.computeIfAbsent(inNether, k -> new HashMap<>());
		Map<Holder<Biome>, Integer> sides = new HashMap<>();
		// Sample points sit on a fixed world grid, not one relative to the centre, so nearby centres reuse them.
		for (int gz = Math.floorDiv(cz - reach, BIOME_STEP); gz <= Math.floorDiv(cz + reach, BIOME_STEP); gz++) {
			for (int gx = Math.floorDiv(cx - reach, BIOME_STEP); gx <= Math.floorDiv(cx + reach, BIOME_STEP); gx++) {
				Holder<Biome>[] column = this.column(inNether, cache, gx, gz);
				int side = Math.max(1, sideFor(gx * BIOME_STEP - cx, gz * BIOME_STEP - cz));
				for (int i = 0; i < heights.length; i++) {
					String group = roomy(column[i]);
					if (group == null
						|| group.equals(roomy(this.column(inNether, cache, gx + 1, gz)[i]))
						&& group.equals(roomy(this.column(inNether, cache, gx, gz + 1)[i]))
						&& group.equals(roomy(this.column(inNether, cache, gx + 1, gz + 1)[i]))) {
						sides.merge(column[i], side, Math::min);
					}
				}
			}
		}
		return sides;
	}

	/** The biomes at one point of the sample grid, one per sample height. */
	private Holder<Biome>[] column(final boolean inNether, final Map<Long, Holder<Biome>[]> cache, final int gx, final int gz) {
		int[] heights = inNether ? NETHER_BIOME_HEIGHTS : OVERWORLD_BIOME_HEIGHTS;
		return cache.computeIfAbsent(((long)gx << 32) | (gz & 0xFFFFFFFFL), k -> {
			@SuppressWarnings("unchecked")
			Holder<Biome>[] sampled = new Holder[heights.length];
			for (int i = 0; i < heights.length; i++) {
				sampled[i] = this.probe.biome(inNether, QuartPos.fromBlock(gx * BIOME_STEP), QuartPos.fromBlock(heights[i]), QuartPos.fromBlock(gz * BIOME_STEP));
			}
			return sampled;
		});
	}

	private static @Nullable String roomy(final Holder<Biome> biome) {
		return biome.unwrapKey().map(key -> ROOMY_BIOMES.get(key.identifier().getPath())).orElse(null);
	}

	// ---- shared ----

	/** The smallest side whose square around the centre contains the column at this offset. Mirrors {@link Region#of}. */
	static int sideFor(final int dx, final int dz) {
		return Math.max(dx >= 0 ? 2 * dx + 1 : -2 * dx, dz >= 0 ? 2 * dz + 1 : -2 * dz);
	}

	private <T> @Nullable HolderSet<T> holderSet(final ResourceKey<Registry<T>> registryKey, final String spec) {
		List<Holder<T>> holders = this.holders(registryKey, spec);
		return holders.isEmpty() ? null : HolderSet.direct(holders);
	}

	private <T> List<Holder<T>> holders(final ResourceKey<Registry<T>> registryKey, final String spec) {
		Registry<T> registry = this.server.registryAccess().lookupOrThrow(registryKey);
		List<Holder<T>> out = new ArrayList<>();
		if (spec.startsWith("#")) {
			registry.get(TagKey.create(registryKey, Identifier.parse(spec.substring(1)))).ifPresent(set -> set.forEach(out::add));
		} else {
			registry.get(Identifier.parse(spec)).ifPresent(out::add);
		}
		if (out.isEmpty()) {
			this.problems.add("nothing in " + registryKey.identifier().getPath() + " matches '" + spec + "'");
		}
		return out;
	}

	private static JsonObject readTable() {
		try (InputStream in = Feasibility.class.getResourceAsStream("/eyw/requirements.json")) {
			if (in == null) {
				throw new IllegalStateException("eyw/requirements.json is missing from the mod jar");
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
				return JsonParser.parseReader(reader).getAsJsonObject();
			}
		} catch (IOException e) {
			throw new IllegalStateException("Could not read eyw/requirements.json", e);
		}
	}

	/** Groups the unreachable advancements by the thing that blocks them, most blocked first. */
	public static Map<String, List<Entry>> blockedByReason(final Report report) {
		Map<String, List<Entry>> byReason = new LinkedHashMap<>();
		report.entries().stream()
			.filter(e -> !e.reachable())
			.sorted(Comparator.comparing((Entry e) -> e.need().why()).thenComparing(e -> e.id().toString()))
			.forEach(e -> byReason.computeIfAbsent(e.need().why(), k -> new ArrayList<>()).add(e));
		return byReason;
	}
}
