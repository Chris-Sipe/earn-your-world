package dev.eyw.test;

import dev.eyw.ChunkStash;
import dev.eyw.EywConfig;
import dev.eyw.EywState;
import dev.eyw.Feasibility;
import java.util.List;
import dev.eyw.Progress;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import dev.eyw.LeafDecay;
import dev.eyw.Region;
import dev.eyw.Revealer;
import dev.eyw.Runtime;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Runs on the headless test server, whose world is created with the mod active:
 * a flat overworld and a normally generated Nether.
 */
public class EywGameTest {
	/** One sequential scenario, because every step changes the same world-wide state. */
	@GameTest(maxTicks = 400)
	public void worldStartsAsOneColumnAndGrows(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = Runtime.state(server);
		helper.assertTrue(state != null, "a newly created world should be an Earn Your World world");
		Progress.setPoints(server, state, 0);

		ServerLevel overworld = server.overworld();
		ServerLevel nether = server.getLevel(Level.NETHER);
		int cx = state.centerX();
		int cz = state.centerZ();
		int ncx = Math.floorDiv(cx, 8);
		int ncz = Math.floorDiv(cz, 8);

		for (ServerLevel level : new ServerLevel[] {overworld, nether}) {
			int x = level == overworld ? cx : ncx;
			int z = level == overworld ? cz : ncz;
			String name = level.dimension().identifier().toString();
			helper.assertTrue(solidBlocks(level, x, z) > 0, name + ": the centre column should have terrain");
			helper.assertTrue(solidBlocks(level, x + 1, z) == 0, name + ": the column next to the centre should be void");
			helper.assertTrue(solidBlocks(level, x - 1, z - 1) == 0, name + ": the diagonal neighbour should be void");
			helper.assertTrue(solidBlocks(level, x + 70, z + 70) == 0, name + ": a far chunk should be void");
			helper.assertTrue(level.getChunkAt(new BlockPos(x + 70, 0, z + 70)).hasAttached(ChunkStash.TYPE), name + ": a far chunk should keep its terrain stashed");
		}

		// Water that poured off the edge into a void column must not stop that column from being revealed.
		for (int y = overworld.getMinY(); y <= overworld.getMinY() + 300; y++) {
			overworld.setBlock(new BlockPos(cx + 5, y, cz), net.minecraft.world.level.block.Blocks.WATER.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 8), 0);
		}
		// 10 blocks earned: every edge is 10 out from the centre, side 21.
		Progress.setPoints(server, state, 10);
		Revealer.flush(overworld);
		Revealer.flush(nether);
		for (ServerLevel level : new ServerLevel[] {overworld, nether}) {
			int x = level == overworld ? cx : ncx;
			int z = level == overworld ? cz : ncz;
			String name = level.dimension().identifier().toString();
			helper.assertTrue(solidBlocks(level, x + 10, z + 10) > 0, name + ": +10 should be revealed at side 21");
			helper.assertTrue(solidBlocks(level, x - 10, z - 10) > 0, name + ": -10 should be revealed at side 21");
			helper.assertTrue(solidBlocks(level, x + 11, z) == 0, name + ": +11 should still be void at side 21");
			if (level == overworld) {
				// What is left of the poured water above the new terrain has to be told to flow again, or it hangs there.
				BlockPos left = new BlockPos(x + 5, level.getMinY() + 300, z);
				helper.assertTrue(!level.getFluidState(left).isEmpty() && level.getFluidTicks().hasScheduledTick(left, level.getFluidState(left).getType()),
					"poured water left above revealed terrain should be scheduled to update");
				helper.assertTrue(level.getBlockState(new BlockPos(x + 5, level.getMinY(), z)).is(net.minecraft.world.level.block.Blocks.BEDROCK),
					"a void column that filled with falling water should still get its terrain back");
			}
			helper.assertTrue(solidBlocks(level, x, z - 11) == 0, name + ": -11 should still be void at side 21");
		}

		// Water and lava stop at the edge as if it were a wall: nothing pours into the void.
		for (ServerLevel level : new ServerLevel[] {overworld, nether}) {
			int x = level == overworld ? cx : ncx;
			int z = level == overworld ? cz : ncz;
			String name = level.dimension().identifier().toString();
			net.minecraft.world.level.block.Block liquid = level == overworld ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.LAVA;
			// Sitting on the edge column, one block above the highest thing in it, with open air on every side.
			BlockPos source = new BlockPos(x + 10, level.getMaxY() - 20, z - 3);
			level.setBlock(source.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 0);
			level.setBlock(source, liquid.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_SKIP_ON_PLACE);
			level.getFluidState(source).tick(level, source, level.getBlockState(source));
			helper.assertTrue(!level.getFluidState(source.west()).isEmpty(), name + ": liquid on the edge should still flow inward");
			helper.assertTrue(level.getBlockState(source.east()).isAir(), name + ": liquid on the edge should not flow out over it, found " + level.getBlockState(source.east()));
			// Falling counts too: a source hung just inside, over a block that is outside, has nowhere to go.
			helper.assertTrue(level.getBlockState(source.east().below()).isAir(), name + ": nor fall down the outside");
		}
		// A world from before the edge held liquid has old spills hanging outside it. They are cleared when their chunk loads.
		for (ServerLevel level : new ServerLevel[] {overworld, nether}) {
			int x = level == overworld ? cx : ncx;
			int z = level == overworld ? cz : ncz;
			String name = level.dimension().identifier().toString();
			net.minecraft.world.level.block.Block liquid = level == overworld ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.LAVA;
			BlockPos spilled = new BlockPos(x + 11, level.getMaxY() - 40, z + 5);
			BlockPos placed = spilled.south();
			BlockPos inside = new BlockPos(x + 10, level.getMaxY() - 40, z + 5);
			level.setBlock(spilled, liquid.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 8), 0);
			level.setBlock(spilled.below(), liquid.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 8), 0);
			level.setBlock(placed, liquid.defaultBlockState(), 0);
			level.setBlock(inside, liquid.defaultBlockState().setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL, 3), 0);
			int drained = dev.eyw.EdgeLiquid.drain(level, level.getChunkAt(spilled));
			helper.assertTrue(drained == 2 && level.getBlockState(spilled).isAir() && level.getBlockState(spilled.below()).isAir(),
				name + ": liquid that flowed out before the edge held it should be cleared, cleared " + drained);
			helper.assertTrue(level.getFluidState(placed).isSource(), name + ": a source somebody placed out there is theirs and stays");
			helper.assertTrue(!level.getFluidState(inside).isEmpty(), name + ": flowing liquid inside the edge is left alone");
			level.setBlock(placed, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 0);
			level.setBlock(inside, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 0);
		}

		// A second pool on the edge, left alone, to see that growth sets it flowing again.
		BlockPos held = new BlockPos(cx + 10, overworld.getMaxY() - 20, cz + 3);
		overworld.setBlock(held.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 0);
		overworld.setBlock(held, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_SKIP_ON_PLACE);
		helper.assertTrue(!overworld.getFluidTicks().hasScheduledTick(held, net.minecraft.world.level.material.Fluids.WATER), "the held pool starts with nothing scheduled");

		// The border is still smaller than a chunk, yet mobs must be able to spawn in the chunk it sits in.
		dev.eyw.Border.tick(server);
		net.minecraft.world.level.border.WorldBorder border = overworld.getWorldBorder();
		net.minecraft.world.level.ChunkPos centreChunk = net.minecraft.world.level.ChunkPos.containing(new BlockPos(cx, 0, cz));
		helper.assertTrue(!border.isWithinBounds(centreChunk), "the centre chunk should not fit inside the small border");
		helper.assertTrue(dev.eyw.Border.touches(border, centreChunk), "the centre chunk touches the border, so mobs may spawn in it");
		helper.assertTrue(!dev.eyw.Border.touches(border, net.minecraft.world.level.ChunkPos.containing(new BlockPos(cx + 70, 0, cz + 70))),
			"a chunk outside the border should not allow mob spawning");

		// A chunk that is entirely inside the square gives up its stash.
		Progress.setPoints(server, state, 100);
		Revealer.flush(overworld);
		LevelChunk centre = overworld.getChunkAt(new BlockPos(cx, 0, cz));
		helper.assertTrue(!centre.hasAttached(ChunkStash.TYPE), "a fully revealed chunk should drop its stash");
		helper.assertTrue(solidBlocks(overworld, cx + 90, cz) > 0, "+90 should be revealed at side 201");
		helper.assertTrue(solidBlocks(overworld, cx + 101, cz) == 0, "+101 should still be void at side 201");
		helper.assertTrue(overworld.getFluidTicks().hasScheduledTick(held, net.minecraft.world.level.material.Fluids.WATER),
			"water that was held at the old edge should be told to flow once the world has grown past it");

		// A chunk first generated after the area has grown is carved against the current size.
		helper.assertTrue(solidBlocks(overworld, cx + 97, cz + 97) > 0, "a late-generated chunk inside the square should have terrain");
		helper.assertTrue(solidBlocks(overworld, cx + 97, cz + 300) == 0, "a late-generated chunk outside the square should be void");

		HomecomingGameTest.openingTheWorld(helper, server, 100);
		helper.succeed();
	}

	@GameTest
	public void advancementsAwardBlocksByTier(final GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		EywState state = Runtime.state(server);
		helper.assertTrue(state != null, "world should be active");
		EywConfig config = EywConfig.get();
		ServerPlayer player = helper.makeMockServerPlayerInLevel();

		int tasks = 0, goals = 0, challenges = 0, hidden = 0;
		AdvancementHolder task = null, goal = null, challenge = null, secret = null, recipe = null;
		for (AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
			DisplayInfo display = holder.value().display().orElse(null);
			if (dev.eyw.Homecoming.outsideTheCount(holder.id())) {
				continue;
			}
			if (display == null) {
				recipe = holder;
			} else if (display.hidden()) {
				hidden++;
				secret = holder;
			} else {
				switch (display.type()) {
					case GOAL -> {
						goals++;
						goal = holder;
					}
					case CHALLENGE -> {
						challenges++;
						challenge = holder;
					}
					default -> {
						tasks++;
						task = holder;
					}
				}
			}
		}
		System.out.println("[eyw-test] advancement tiers: tasks=" + tasks + " goals=" + goals + " challenges=" + challenges + " hidden=" + hidden);
		helper.assertTrue(task != null && goal != null && challenge != null && secret != null && recipe != null, "expected every kind of advancement to exist");

		int before = state.points();
		complete(player, recipe);
		helper.assertTrue(state.points() == before, "recipe unlocks should not count");
		complete(player, task);
		helper.assertTrue(state.points() == before + config.taskBlocks, "a task should award taskBlocks");
		complete(player, goal);
		complete(player, challenge);
		complete(player, secret);
		int expected = before + config.taskBlocks + config.goalBlocks + config.challengeBlocks + config.hiddenBlocks;
		helper.assertTrue(state.points() == expected, "expected " + expected + " points but found " + state.points());

		// A second player earning the same advancement must not grow the shared world again.
		ServerPlayer other = helper.makeMockServerPlayerInLevel();
		complete(other, task);
		helper.assertTrue(state.points() == expected, "an advancement should only count once per world");

		Progress.setPoints(server, state, before);
		helper.succeed();
	}

	/** The requirements table must only name advancements, blocks, structures and biomes this game version has. */
	@GameTest
	public void feasibilityTableMatchesTheGame(final GameTestHelper helper) {
		List<String> problems = Feasibility.validate(helper.getLevel().getServer());
		helper.assertTrue(problems.isEmpty(), "requirements.json: " + String.join("; ", problems));
		helper.succeed();
	}

	@GameTest(maxTicks = 100)
	public void leavesOfAHiddenLogDecay(final GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos start = helper.absolutePos(new BlockPos(1, 2, 1));
		// Three leaves that still count from a log that is not there, as at the edge of the world.
		for (int i = 0; i < 3; i++) {
			level.setBlock(start.east(i), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, i + 1),
				Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		LeafDecay.refresh(level, start.above());
		helper.runAfterDelay(40, () -> {
			for (int i = 0; i < 3; i++) {
				BlockState state = level.getBlockState(start.east(i));
				helper.assertTrue(!state.hasProperty(LeavesBlock.DISTANCE) || state.getValue(LeavesBlock.DISTANCE) == 7,
					"a leaf with no log should count itself as unattached, found " + state);
			}
			helper.succeed();
		});
	}

	@GameTest
	public void regionGrowsMonotonically(final GameTestHelper helper) {
		Region previous = Region.of(7, -3, 1);
		helper.assertTrue(previous.contains(7, -3) && previous.side() == 1, "side 1 is exactly the centre column");
		for (int side = 2; side <= 64; side++) {
			Region next = Region.of(7, -3, side);
			helper.assertTrue(next.side() == side, "side length should match");
			helper.assertTrue(
				next.minX() <= previous.minX() && next.maxX() >= previous.maxX() && next.minZ() <= previous.minZ() && next.maxZ() >= previous.maxZ(),
				"side " + side + " should contain side " + (side - 1)
			);
			previous = next;
		}
		helper.succeed();
	}

	private static void complete(final ServerPlayer player, final AdvancementHolder holder) {
		for (String criterion : holder.value().criteria().keySet()) {
			player.getAdvancements().award(holder, criterion);
		}
	}

	private static int solidBlocks(final ServerLevel level, final int x, final int z) {
		LevelChunk chunk = level.getChunkAt(new BlockPos(x, 0, z));
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int count = 0;
		for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
			if (!chunk.getBlockState(pos.set(x, y, z)).isAir()) {
				count++;
			}
		}
		return count;
	}
}
