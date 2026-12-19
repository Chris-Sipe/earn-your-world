package dev.eyw;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * Looks through seeds for one with a centre from which every advancement is in reach.
 *
 * <p>The rarest things decide it, so they are looked for first: a woodland mansion, then every surface biome of
 * Adventuring Time close enough to it. Only where both hold is the full feasibility pass run, on the seed's layout
 * alone, with no world created.
 */
public final class SeedScout {
	/** How far from the origin mansions are considered. Strongholds thin out beyond this. */
	private static final int MANSION_RANGE = 16000;
	private static final int GRID = 128;
	/** Everything rare has to lie within this many blocks of the centre. A little inside what a finished run unlocks. */
	private static final int REACH = 2000;
	private static final int WINDOW = 2 * REACH;
	private static final List<String> CAVE_BIOMES = List.of("lush_caves", "dripstone_caves", "deep_dark", "sulfur_caves", "ice_caves");
	/** Travelling 7 km needs a wider world than a finished run has, on every seed. */
	private static final String NEVER = "nether/fast_travel";

	public record Result(long seed, int x, int z, int reachable, int total, int mansions, int windows, List<String> missing) {
		public boolean complete() {
			return this.missing.isEmpty() && this.reachable > 0;
		}
	}

	/** Scouts random seeds on background threads and appends one line per seed to eyw-scout.tsv. */
	public static void run(final MinecraftServer server, final int seeds) {
		int threads = Math.max(1, java.lang.Runtime.getRuntime().availableProcessors() - 4);
		ExecutorService pool = Executors.newFixedThreadPool(threads, r -> {
			Thread thread = new Thread(r, "eyw-scout");
			thread.setDaemon(true);
			return thread;
		});
		Path out = Path.of("eyw-scout.tsv");
		AtomicInteger done = new AtomicInteger();
		AtomicInteger hits = new AtomicInteger();
		long started = System.nanoTime();
		for (int i = 0; i < seeds; i++) {
			long seed = ThreadLocalRandom.current().nextLong();
			pool.execute(() -> {
				try {
					Result result = scout(server, seed);
					String line = result.seed() + "\t" + result.x() + "\t" + result.z() + "\t" + result.reachable() + "\t" + result.total()
						+ "\t" + result.mansions() + "\t" + result.windows() + "\t" + String.join(",", result.missing()) + "\n";
					synchronized (SeedScout.class) {
						Files.writeString(out, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
					}
					if (result.complete()) {
						hits.incrementAndGet();
					}
				} catch (IOException | RuntimeException e) {
					EarnYourWorld.LOGGER.error("Scouting seed {} failed", seed, e);
				}
				int n = done.incrementAndGet();
				if (n % 25 == 0 || n == seeds) {
					EarnYourWorld.LOGGER.info("Scouted {} of {} seeds, {} complete, {} s", n, seeds, hits.get(), (System.nanoTime() - started) / 1_000_000_000L);
				}
			});
		}
		pool.shutdown();
	}

	public static Result scout(final MinecraftServer server, final long seed) {
		WorldProbe.Seed probe = new WorldProbe.Seed(server, seed);
		Registry<Biome> biomeRegistry = server.registryAccess().lookupOrThrow(Registries.BIOME);
		List<Holder<Biome>> required = requiredSurfaceBiomes(server, biomeRegistry);
		Map<Holder<Biome>, Integer> requiredIndex = new HashMap<>();
		for (int i = 0; i < required.size(); i++) {
			requiredIndex.put(required.get(i), i);
		}
		Holder<Structure> mansion = server.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(BuiltinStructures.WOODLAND_MANSION).orElseThrow();
		List<ChunkPos> mansions = probe.startsWithin(HolderSet.direct(mansion), 0, 0, MANSION_RANGE);

		Map<Long, Integer> samples = new HashMap<>();
		Result best = new Result(seed, 0, 0, 0, 0, mansions.size(), 0, List.of("no mansion with every biome nearby"));
		int windows = 0;
		int bestSeen = -1;
		int closest = Integer.MAX_VALUE;
		for (ChunkPos start : mansions) {
			int mx = Math.floorDiv(start.getMinBlockX(), GRID);
			int mz = Math.floorDiv(start.getMinBlockZ(), GRID);
			int span = WINDOW / GRID;
			// Each sample is the index of a required biome, or -1.
			int size = 2 * span + 1;
			int[] grid = new int[size * size];
			boolean[] seen = new boolean[required.size()];
			int seenCount = 0;
			for (int gz = 0; gz < size; gz++) {
				for (int gx = 0; gx < size; gx++) {
					int wx = mx - span + gx;
					int wz = mz - span + gz;
					int index = samples.computeIfAbsent(((long)wx << 32) | (wz & 0xFFFFFFFFL), k -> requiredIndex.getOrDefault(probe.surfaceBiome(wx * GRID, wz * GRID), -1));
					grid[gz * size + gx] = index;
					if (index >= 0 && !seen[index]) {
						seen[index] = true;
						seenCount++;
					}
				}
			}
			if (seenCount < required.size()) {
				if (best.reachable() == 0 && seenCount > bestSeen) {
					bestSeen = seenCount;
					List<String> absent = new ArrayList<>();
					for (int i = 0; i < seen.length; i++) {
						if (!seen[i]) {
							absent.add(required.get(i).unwrapKey().map(key -> key.identifier().getPath()).orElse("?"));
						}
					}
					best = new Result(seed, start.getMinBlockX(), start.getMinBlockZ(), 0, 0, mansions.size(), 0, absent);
				}
				continue;
			}
			windows++;

			// Rate each possible centre by how far its furthest rare thing is.
			int half = REACH / GRID;
			List<int[]> centres = new ArrayList<>();
			int[] nearest = new int[required.size()];
			for (int cz = span - half; cz <= span + half; cz++) {
				for (int cx = span - half; cx <= span + half; cx++) {
					java.util.Arrays.fill(nearest, Integer.MAX_VALUE);
					for (int gz = 0; gz < size; gz++) {
						int dz = Math.abs(gz - cz);
						for (int gx = 0; gx < size; gx++) {
							int index = grid[gz * size + gx];
							if (index >= 0) {
								int distance = Math.max(dz, Math.abs(gx - cx));
								if (distance < nearest[index]) {
									nearest[index] = distance;
								}
							}
						}
					}
					int worst = Math.max(Math.abs(cx - span), Math.abs(cz - span));
					for (int distance : nearest) {
						worst = Math.max(worst, distance);
					}
					if (best.reachable() == 0 && worst * GRID < closest) {
						closest = worst * GRID;
						best = new Result(seed, (mx - span + cx) * GRID, (mz - span + cz) * GRID, 0, 0, mansions.size(), windows, List.of("spread " + closest));
					}
					if (worst * GRID <= REACH) {
						centres.add(new int[] {(mx - span + cx) * GRID, (mz - span + cz) * GRID, worst});
					}
				}
			}
			centres.sort(Comparator.comparingInt(c -> c[2]));
			int tried = 0;
			int[] last = null;
			for (int[] centre : centres) {
				if (last != null && Math.max(Math.abs(centre[0] - last[0]), Math.abs(centre[1] - last[1])) < 512) {
					continue;
				}
				last = centre;
				Result result = judge(server, probe, centre[0], centre[1], mansions.size(), windows);
				if (result.reachable() > best.reachable()) {
					best = result;
				}
				if (result.complete() || ++tried >= 3) {
					break;
				}
			}
			if (best.complete()) {
				break;
			}
		}
		return new Result(best.seed(), best.x(), best.z(), best.reachable(), best.total(), mansions.size(), windows, best.missing());
	}

	/** The quick feasibility pass for one centre of a seed, with what is left out of reach. */
	public static Result judge(final MinecraftServer server, final WorldProbe.Seed probe, final int x, final int z, final int mansions, final int windows) {
		Feasibility.Report report = Feasibility.analyse(server, x, z, new Feasibility.Shared(), false, probe);
		List<String> missing = new ArrayList<>();
		for (Feasibility.Entry entry : report.entries()) {
			if (!entry.reachable() && !entry.id().getPath().equals(NEVER)) {
				missing.add(entry.id().getPath() + " <" + entry.need().why() + ">");
			}
		}
		return new Result(probe.seed(), x, z, (int)report.reachableCount(), report.entries().size(), mansions, windows, missing);
	}

	private static List<Holder<Biome>> requiredSurfaceBiomes(final MinecraftServer server, final Registry<Biome> registry) {
		List<Holder<Biome>> out = new ArrayList<>();
		AdvancementHolder holder = server.getAdvancements().get(Identifier.withDefaultNamespace("adventure/adventuring_time"));
		if (holder != null) {
			for (String criterion : holder.value().criteria().keySet()) {
				Identifier id = Identifier.tryParse(criterion);
				Optional<Holder.Reference<Biome>> biome = id == null ? Optional.empty() : registry.get(id);
				if (biome.isPresent() && !CAVE_BIOMES.contains(id.getPath())) {
					out.add(biome.get());
				}
			}
		}
		return out;
	}

	private SeedScout() {
	}
}
