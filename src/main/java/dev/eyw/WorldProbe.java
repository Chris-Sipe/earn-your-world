package dev.eyw;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.jspecify.annotations.Nullable;

/** Where {@link Feasibility} looks up biomes and structures: the running world, or the layout of any other seed. */
public interface WorldProbe {
	boolean hasNether();

	Holder<Biome> biome(boolean inNether, int quartX, int quartY, int quartZ);

	/** Where the nearest of these structures starts, or null if none lies within that many placement grid cells. */
	@Nullable BlockPos nearestStructure(boolean inNether, HolderSet<Structure> wanted, int x, int z, int cells);

	/** The running world. Exact: structure lookups go through the game's own locate code. */
	final class Live implements WorldProbe {
		private final ServerLevel overworld;
		private final @Nullable ServerLevel nether;

		public Live(final MinecraftServer server) {
			this.overworld = server.overworld();
			this.nether = EywConfig.get().affectNether ? server.getLevel(Level.NETHER) : null;
		}

		@Override
		public boolean hasNether() {
			return this.nether != null;
		}

		@Override
		public Holder<Biome> biome(final boolean inNether, final int quartX, final int quartY, final int quartZ) {
			return (inNether ? this.nether : this.overworld).getUncachedBiome(QuartPos.toBlock(quartX), QuartPos.toBlock(quartY), QuartPos.toBlock(quartZ));
		}

		@Override
		public @Nullable BlockPos nearestStructure(final boolean inNether, final HolderSet<Structure> wanted, final int x, final int z, final int cells) {
			ServerLevel level = inNether ? this.nether : this.overworld;
			Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator().findNearestMapStructure(level, wanted, new BlockPos(x, 64, z), cells, false);
			return found == null ? null : found.getFirst();
		}
	}

	/**
	 * Another seed of the same world type, worked out from the generator's noise alone: no world, no chunks.
	 *
	 * <p>Biomes are exact. Structures are an estimate: a structure is taken to exist where its placement grid puts it and
	 * the biome there allows it, which skips the terrain checks the game makes when it really builds one. Good enough to
	 * choose a seed; the choice is then checked against the real world. Safe to use from any thread.
	 */
	final class Seed implements WorldProbe {
		/** High enough to be above ground everywhere, so the biome read is the surface one and never a cave biome. */
		private static final int SURFACE_Y = 200;

		private final long seed;
		private final Dimension overworld;
		private final @Nullable Dimension nether;

		public Seed(final MinecraftServer server, final long seed) {
			this.seed = seed;
			this.overworld = new Dimension(server, server.overworld(), seed);
			ServerLevel netherLevel = EywConfig.get().affectNether ? server.getLevel(Level.NETHER) : null;
			this.nether = netherLevel == null ? null : new Dimension(server, netherLevel, seed);
		}

		public long seed() {
			return this.seed;
		}

		@Override
		public boolean hasNether() {
			return this.nether != null;
		}

		@Override
		public Holder<Biome> biome(final boolean inNether, final int quartX, final int quartY, final int quartZ) {
			return (inNether ? this.nether : this.overworld).biomes.getNoiseBiome(quartX, quartY, quartZ);
		}

		public Holder<Biome> surfaceBiome(final int x, final int z) {
			return this.overworld.biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(SURFACE_Y), QuartPos.fromBlock(z));
		}

		@Override
		public @Nullable BlockPos nearestStructure(final boolean inNether, final HolderSet<Structure> wanted, final int x, final int z, final int cells) {
			Dimension dimension = inNether ? this.nether : this.overworld;
			BlockPos best = null;
			long bestDistance = Long.MAX_VALUE;
			for (Holder<StructureSet> set : dimension.state.possibleStructureSets()) {
				if (set.value().structures().stream().noneMatch(entry -> wanted.contains(entry.structure()))) {
					continue;
				}
				for (ChunkPos chunk : this.starts(dimension, set.value(), wanted, x, z, cells)) {
					long dx = chunk.getMinBlockX() - x;
					long dz = chunk.getMinBlockZ() - z;
					long distance = dx * dx + dz * dz;
					if (distance < bestDistance) {
						bestDistance = distance;
						best = new BlockPos(chunk.getMinBlockX(), 64, chunk.getMinBlockZ());
					}
				}
			}
			return best;
		}

		/** Every overworld chunk within that many blocks where one of the wanted structures is estimated to start. */
		public List<ChunkPos> startsWithin(final HolderSet<Structure> wanted, final int x, final int z, final int blocks) {
			List<ChunkPos> out = new ArrayList<>();
			for (Holder<StructureSet> set : this.overworld.state.possibleStructureSets()) {
				if (set.value().structures().stream().anyMatch(entry -> wanted.contains(entry.structure()))
					&& set.value().placement() instanceof RandomSpreadStructurePlacement spread) {
					out.addAll(this.starts(this.overworld, set.value(), wanted, x, z, blocks / (spread.spacing() * 16) + 1));
				}
			}
			return out;
		}

		private List<ChunkPos> starts(final Dimension dimension, final StructureSet set, final HolderSet<Structure> wanted, final int x, final int z, final int cells) {
			List<ChunkPos> out = new ArrayList<>();
			StructurePlacement placement = set.placement();
			if (placement instanceof ConcentricRingsStructurePlacement rings) {
				List<ChunkPos> positions = dimension.state.getRingPositionsFor(rings);
				if (positions != null) {
					out.addAll(positions);
				}
			} else if (placement instanceof RandomSpreadStructurePlacement spread) {
				int spacing = spread.spacing();
				int cellX = Math.floorDiv(x >> 4, spacing);
				int cellZ = Math.floorDiv(z >> 4, spacing);
				for (int dz = -cells; dz <= cells; dz++) {
					for (int dx = -cells; dx <= cells; dx++) {
						ChunkPos chunk = spread.getPotentialStructureChunk(this.seed, (cellX + dx) * spacing, (cellZ + dz) * spacing);
						if (spread.isStructureChunk(dimension.state, chunk.x(), chunk.z()) && this.picks(dimension, set, chunk, wanted)) {
							out.add(chunk);
						}
					}
				}
			}
			return out;
		}

		/** Mirrors the weighted choice in ChunkGenerator.createStructures, with the biome test standing in for a real build. */
		private boolean picks(final Dimension dimension, final StructureSet set, final ChunkPos chunk, final HolderSet<Structure> wanted) {
			List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(set.structures());
			if (options.size() == 1) {
				return wanted.contains(options.get(0).structure()) && this.allowed(dimension, options.get(0).structure(), chunk);
			}
			WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
			random.setLargeFeatureSeed(this.seed, chunk.x(), chunk.z());
			int total = 0;
			for (StructureSet.StructureSelectionEntry option : options) {
				total += option.weight();
			}
			while (!options.isEmpty()) {
				int choice = random.nextInt(total);
				int index = 0;
				for (StructureSet.StructureSelectionEntry option : options) {
					choice -= option.weight();
					if (choice < 0) {
						break;
					}
					index++;
				}
				StructureSet.StructureSelectionEntry selected = options.get(index);
				if (this.allowed(dimension, selected.structure(), chunk)) {
					return wanted.contains(selected.structure());
				}
				options.remove(index);
				total -= selected.weight();
			}
			return false;
		}

		private boolean allowed(final Dimension dimension, final Holder<Structure> structure, final ChunkPos chunk) {
			String path = structure.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
			int y = dimension == this.nether ? 48 : switch (path) {
				case "ancient_city" -> -27;
				case "trial_chambers" -> -30;
				default -> SURFACE_Y;
			};
			Holder<Biome> biome = dimension.biomes.getNoiseBiome(QuartPos.fromBlock(chunk.getMinBlockX() + 8), QuartPos.fromBlock(y), QuartPos.fromBlock(chunk.getMinBlockZ() + 8));
			return structure.value().biomes().contains(biome);
		}

		private static final class Dimension {
			final NoiseBiomeResolver biomes;
			final ChunkGeneratorStructureState state;

			Dimension(final MinecraftServer server, final ServerLevel level, final long seed) {
				ChunkGenerator generator = level.getChunkSource().getGenerator();
				if (!(generator instanceof NoiseBasedChunkGenerator noise)) {
					throw new IllegalStateException("Seeds can only be compared for a noise-generated world");
				}
				RandomState randomState = RandomState.createForGenerator(server.registryAccess().lookupOrThrow(Registries.NOISE), seed, generator, level);
				this.biomes = generator.getBiomeSource().createUncachedResolver(randomState);
				this.state = generator.createState(server.registryAccess().lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
			}
		}
	}
}
