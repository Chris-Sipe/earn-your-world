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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * Works out which advancements a world can reach, given where its centre is.
 *
 * <p>Every advancement has a list of things it needs from the world (requirements.json). Each need is turned into
 * the smallest world size that contains it: ores and fluids by counting the real hidden blocks near the centre,
 * structures and biomes by asking the generator. Then the run is played forward: earn everything the current size
 * allows, grow by the blocks those award, repeat. Growing never removes anything, so this greedy pass is exact for
 * the needs it knows about. Where that stalls, the keep-growing rule (see {@link Progress#keepGrowing}) takes the world
 * on to the nearest thing still missing, so with that rule on only things the generator cannot find at all are out of reach.
 *
 * <p>Server thread only. A full analysis generates the chunks near the centre as far as FEATURES and takes a few seconds.
 */
public final class Feasibility {
	public static final int UNREACHABLE = Integer.MAX_VALUE;
	/** Structure searches return where a structure starts; the part a player needs can be this far from it. */
	private static final int STRUCTURE_MARGIN = 16;
	private static final int BIOME_STEP = 32;
	private static final int[] OVERWORLD_BIOME_HEIGHTS = {-40, 0, 64, 140};
	private static final int[] NETHER_BIOME_HEIGHTS = {64};
	/** How far the full analysis looks for things the earned size would never reach: structure grid cells, and blocks for biomes. */
	private static final int FAR_STRUCTURE_CELLS = 48;
	private static final int FAR_BIOME_BLOCKS = 6400;

	/** The world size at which something becomes available, and what decided it. */
	public record Need(int side, String why) {
		static final Need NONE = new Need(0, "");
	}

	public record Entry(Identifier id, int points, Need need, int earnedAtSide) {
		public boolean reachable() {
			return this.earnedAtSide != UNREACHABLE;
		}
	}

	/**
	 * @param earnedSide the size reached on earned blocks alone, before the keep-growing rule adds anything
	 * @param finalSide  the size once everything reachable is earned
	 */
	public record Report(int centerX, int centerZ, int maxSide, int earnedSide, int finalSide, List<Entry> entries, List<Identifier> unchecked) {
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
	/** True for the full analysis of a world that keeps growing: nothing is ruled out for being beyond the earned size. */
	private final boolean far;
	private final ServerLevel overworld;
	private final @Nullable ServerLevel nether;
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
	private int blockScanSide;

	private Feasibility(final MinecraftServer server, final int centerX, final int centerZ, final int maxSide, final Shared shared, final boolean countBlocks) {
		this.server = server;
		this.shared = shared;
		this.countBlocks = countBlocks;
		this.far = countBlocks && EywConfig.get().keepGrowing;
		this.overworld = server.overworld();
		this.nether = EywConfig.get().affectNether ? server.getLevel(Level.NETHER) : null;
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
	 *                    The quick form also leaves the keep-growing rule out, so it counts what earned blocks alone reach.
	 */
	public static Report analyse(final MinecraftServer server, final int centerX, final int centerZ, final Shared shared, final boolean countBlocks) {
		EywConfig config = EywConfig.get();
		List<AdvancementHolder> shown = new ArrayList<>();
		int totalPoints = 0;
		for (AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
			DisplayInfo display = holder.value().display().orElse(null);
			if (display != null) {
				shown.add(holder);
				totalPoints += Progress.blocksFor(display);
			}
		}
		shown.sort(Comparator.comparing(h -> h.id().toString()));
		int maxSide = config.sideFor(totalPoints);
		Feasibility f = new Feasibility(server, centerX, centerZ, maxSide, shared, countBlocks);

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
		int earnedSide = -1;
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
			if (!progressed && earnedSide < 0) {
				earnedSide = side;
			}
			if (!progressed && f.far) {
				// Stalled with things further out: the world grows to the nearest of them.
				int next = UNREACHABLE;
				for (int i = 0; i < ids.size(); i++) {
					if (earnedAt[i] == UNREACHABLE) {
						next = Math.min(next, needs.get(i).side());
					}
				}
				if (next != UNREACHABLE) {
					earnedPoints = Math.max(earnedPoints, config.pointsForSide(next));
					side = config.sideFor(earnedPoints);
					progressed = true;
				}
			}
		}

		List<Entry> entries = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			entries.add(new Entry(ids.get(i), points.get(i), needs.get(i), earnedAt[i]));
		}
		for (String problem : f.problems) {
			EarnYourWorld.LOGGER.warn("Feasibility table: {}", problem);
		}
		return new Report(centerX, centerZ, maxSide, earnedSide, side, entries, unchecked);
	}

	/** Entries in requirements.json that name something this game version does not have. Empty when the table is sound. */
	public static List<String> validate(final MinecraftServer server) {
		Feasibility f = new Feasibility(server, 0, 0, 1, new Shared(), false);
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
					case "side", "advancement_biomes" -> {
					}
					case "block" -> this.blocks(parts[1].substring(0, parts[1].lastIndexOf(':')));
					case "structure" -> this.holders(this.overworld, Registries.STRUCTURE, parts[1]);
					case "nether_structure" -> this.holders(this.overworld, Registries.STRUCTURE, parts[1]);
					case "biome", "nether_biome" -> this.holders(this.overworld, Registries.BIOME, parts[1]);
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
			case "structure" -> this.structure(this.overworld, this.centerX, this.centerZ, parts[1]);
			case "nether_structure" -> this.nether == null
				? Need.NONE
				: this.structure(this.nether, Math.floorDiv(this.centerX, 8), Math.floorDiv(this.centerZ, 8), parts[1]);
			case "biome" -> this.biome(false, parts[1]);
			case "nether_biome" -> this.nether == null ? Need.NONE : this.biome(true, parts[1]);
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
		return side > this.maxSide && !this.far ? new Need(UNREACHABLE, what + " (the world tops out at " + this.maxSide + ")") : new Need(side, what);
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

	private Need structure(final ServerLevel level, final int cx, final int cz, final String spec) {
		String what = spec.replace("#minecraft:", "").replace("minecraft:", "").replace('_', ' ') + (level == this.nether ? " (Nether)" : "");
		HolderSet<Structure> wanted = this.holderSet(level, Registries.STRUCTURE, spec);
		if (wanted == null) {
			return new Need(UNREACHABLE, what + " (not in this game version)");
		}
		// The radius is in placement grid cells, which are at least 12 chunks for everything looked up here.
		int cells = Math.max(this.far ? FAR_STRUCTURE_CELLS : 2, this.maxSide / 2 / (12 * 16) + 2);
		Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator().findNearestMapStructure(level, wanted, new BlockPos(cx, 64, cz), cells, false);
		if (found == null) {
			return new Need(UNREACHABLE, what + " (none in range)");
		}
		BlockPos pos = found.getFirst();
		int dx = pos.getX() - cx;
		int dz = pos.getZ() - cz;
		int side = sideFor(dx + Integer.signum(dx) * STRUCTURE_MARGIN, dz + Integer.signum(dz) * STRUCTURE_MARGIN);
		int distance = Math.max(Math.abs(dx), Math.abs(dz));
		return this.limit(side, what + " " + distance + " blocks from the centre");
	}

	// ---- biomes ----

	private Need biome(final boolean inNether, final String spec) {
		ServerLevel level = inNether ? this.nether : this.overworld;
		String what = spec.replace("#minecraft:is_", "").replace("#minecraft:", "").replace("minecraft:", "").replace('_', ' ') + " biome" + (inNether ? " (Nether)" : "");
		List<Holder<Biome>> wanted = this.holders(level, Registries.BIOME, spec);
		Map<Holder<Biome>, Integer> sides = this.biomeSides.computeIfAbsent(inNether, this::sampleBiomes);
		int best = UNREACHABLE;
		for (Holder<Biome> biome : wanted) {
			best = Math.min(best, sides.getOrDefault(biome, UNREACHABLE));
		}
		if (best == UNREACHABLE && this.far) {
			int cx = inNether ? Math.floorDiv(this.centerX, 8) : this.centerX;
			int cz = inNether ? Math.floorDiv(this.centerZ, 8) : this.centerZ;
			Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(wanted::contains, new BlockPos(cx, 64, cz), FAR_BIOME_BLOCKS, 64, 64);
			if (found != null) {
				best = Math.max(1, sideFor(found.getFirst().getX() - cx, found.getFirst().getZ() - cz));
			}
		}
		return best == UNREACHABLE ? new Need(UNREACHABLE, what + " (none in range)") : this.limit(best, what + " " + best / 2 + " blocks from the centre");
	}

	private Need advancementBiomes(final @Nullable AdvancementHolder holder) {
		if (holder == null) {
			return Need.NONE;
		}
		Registry<Biome> registry = this.overworld.registryAccess().lookupOrThrow(Registries.BIOME);
		TagKey<Biome> netherTag = TagKey.create(Registries.BIOME, Identifier.withDefaultNamespace("is_nether"));
		Need worst = Need.NONE;
		for (String criterion : holder.value().criteria().keySet()) {
			Identifier id = Identifier.tryParse(criterion);
			Optional<Holder.Reference<Biome>> biome = id == null ? Optional.empty() : registry.get(id);
			if (biome.isEmpty()) {
				continue;
			}
			boolean inNether = biome.get().is(netherTag);
			Need need = inNether && this.nether == null ? Need.NONE : this.any((inNether ? "nether_biome:" : "biome:") + id, null);
			if (need.side() > worst.side()) {
				worst = need;
			}
		}
		return worst;
	}

	/** The world size at which each biome first appears, from the generator's biome layout. No chunks are generated. */
	private Map<Holder<Biome>, Integer> sampleBiomes(final boolean inNether) {
		ServerLevel level = inNether ? this.nether : this.overworld;
		int cx = inNether ? Math.floorDiv(this.centerX, 8) : this.centerX;
		int cz = inNether ? Math.floorDiv(this.centerZ, 8) : this.centerZ;
		int reach = this.maxSide / 2 + BIOME_STEP;
		int[] heights = inNether ? NETHER_BIOME_HEIGHTS : OVERWORLD_BIOME_HEIGHTS;
		Map<Long, Holder<Biome>[]> cache = this.shared.biomes.computeIfAbsent(inNether, k -> new HashMap<>());
		Map<Holder<Biome>, Integer> sides = new HashMap<>();
		// Sample points sit on a fixed world grid, not one relative to the centre, so nearby centres reuse them.
		for (int gz = Math.floorDiv(cz - reach, BIOME_STEP); gz <= Math.floorDiv(cz + reach, BIOME_STEP); gz++) {
			for (int gx = Math.floorDiv(cx - reach, BIOME_STEP); gx <= Math.floorDiv(cx + reach, BIOME_STEP); gx++) {
				int x = gx * BIOME_STEP;
				int z = gz * BIOME_STEP;
				Holder<Biome>[] column = cache.computeIfAbsent(((long)gx << 32) | (gz & 0xFFFFFFFFL), k -> {
					@SuppressWarnings("unchecked")
					Holder<Biome>[] sampled = new Holder[heights.length];
					for (int i = 0; i < heights.length; i++) {
						sampled[i] = level.getUncachedNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(heights[i]), QuartPos.fromBlock(z));
					}
					return sampled;
				});
				int side = Math.max(1, sideFor(x - cx, z - cz));
				for (Holder<Biome> biome : column) {
					sides.merge(biome, side, Math::min);
				}
			}
		}
		return sides;
	}

	// ---- shared ----

	/** The smallest side whose square around the centre contains the column at this offset. Mirrors {@link Region#of}. */
	static int sideFor(final int dx, final int dz) {
		return Math.max(dx >= 0 ? 2 * dx + 1 : -2 * dx, dz >= 0 ? 2 * dz + 1 : -2 * dz);
	}

	private <T> @Nullable HolderSet<T> holderSet(final ServerLevel level, final ResourceKey<Registry<T>> registryKey, final String spec) {
		List<Holder<T>> holders = this.holders(level, registryKey, spec);
		return holders.isEmpty() ? null : HolderSet.direct(holders);
	}

	private <T> List<Holder<T>> holders(final ServerLevel level, final ResourceKey<Registry<T>> registryKey, final String spec) {
		Registry<T> registry = level.registryAccess().lookupOrThrow(registryKey);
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
