package dev.eyw.test;

import dev.eyw.EywState;
import dev.eyw.Runtime;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Opens a real client, creates a normal survival-style world with the mod, and saves screenshots
 * of the starting column and of the world after it grows. The screenshots are for people (and AI
 * agents) to look at; the assertions only cover what the server can vouch for.
 */
public class EywClientTest implements FabricClientGameTest {
	@Override
	public void runTest(final ClientGameTestContext context) {
		try (
			TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed("20261207");
				settings.setAllowCommands(true);
			}).create()
		) {
			TestServerContext server = world.getServer();
			int[] centre = server.computeOnServer(s -> {
				EywState state = Runtime.state(s);
				if (state == null) {
					throw new AssertionError("a world created through the client should be an Earn Your World world");
				}
				int y = s.overworld().getHeight(Heightmap.Types.WORLD_SURFACE, state.centerX(), state.centerZ());
				return new int[] {state.centerX(), y, state.centerZ()};
			});
			int x = centre[0];
			int y = centre[1];
			int z = centre[2];

			world.getConnection().waitForChunksRender();
			context.waitTicks(40);
			shot(context, "01-spawn-first-person");

			// Gallery shots: no HUD, no command echo.
			context.runOnClient(client -> client.gui.hud.toggle());
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("time set noon");
			server.runCommand("gamemode spectator @a");
			view(context, world, x + 14, y + 6, z + 14, x, y - 10, z);
			shot(context, "02-single-column");

			server.runCommand("eyw add 30");
			view(context, world, x + 40, y + 30, z + 40, x, y - 5, z);
			shot(context, "03-side-31");

			server.runCommand("eyw add 120");
			// Stay within the default render distance of the centre.
			view(context, world, x + 30, y + 60, z + 30, x - 20, y - 20, z - 20);
			shot(context, "04-side-151");
			// The tick-driven reveal, not a forced one, must have filled the chunks around the player.
			int[] columns = server.computeOnServer(s -> new int[] {
				solidBlocks(s.overworld(), x + 70, z + 70), solidBlocks(s.overworld(), x - 70, z - 70), solidBlocks(s.overworld(), x + 80, z)
			});
			if (columns[0] == 0 || columns[1] == 0 || columns[2] != 0) {
				throw new AssertionError("after growing to 151: +70/+70=" + columns[0] + " -70/-70=" + columns[1] + " (both should have terrain), +80/0=" + columns[2] + " (should be void)");
			}

			server.runCommand("execute in minecraft:the_nether run tp @a " + (Math.floorDiv(x, 8) + 20) + " 80 " + (Math.floorDiv(z, 8) + 20)
				+ " facing " + Math.floorDiv(x, 8) + " 60 " + Math.floorDiv(z, 8));
			context.waitTicks(60);
			world.getConnection().waitForChunksRender();
			context.waitTicks(100);
			shot(context, "05-nether-side-151-from-inside");
		}
	}

	private static void shot(final ClientGameTestContext context, final String name) {
		context.takeScreenshot(TestScreenshotOptions.of(name).withSize(1920, 1080));
	}

	private static int solidBlocks(final ServerLevel level, final int x, final int z) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) {
			return -1;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int count = 0;
		for (int y = level.getMinY(); y <= level.getMaxY(); y++) {
			if (!chunk.getBlockState(pos.set(x, y, z)).isAir()) {
				count++;
			}
		}
		return count;
	}

	private static void view(
		final ClientGameTestContext context, final TestSingleplayerContext world,
		final int fromX, final int fromY, final int fromZ, final int toX, final int toY, final int toZ
	) {
		world.getServer().runCommand("tp @a " + fromX + " " + fromY + " " + fromZ + " facing " + toX + " " + toY + " " + toZ);
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		// Reveals are spread over several ticks; give them time to reach the client.
		context.waitTicks(100);
	}
}
