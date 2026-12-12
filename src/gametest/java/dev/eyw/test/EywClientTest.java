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

			server.runCommand("eyw add 15");
			view(context, world, x + 40, y + 30, z + 40, x, y - 5, z);
			shot(context, "03-side-31");

			server.runCommand("eyw add 60");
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

			// The server having the terrain is not enough: whole-chunk sends must also have reached the client.
			int seenByClient = context.computeOnClient(client -> {
				int count = 0;
				BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
				for (int cy = client.level.getMinY(); cy <= client.level.getMaxY(); cy++) {
					if (!client.level.getBlockState(pos.set(x + 60, cy, z + 60)).isAir()) {
						count++;
					}
				}
				return count;
			});
			if (seenByClient == 0) {
				throw new AssertionError("the client sees no terrain at +60/+60 after growing to 151");
			}

			double[] border = server.computeOnServer(s -> new double[] {
				s.overworld().getWorldBorder().getLerpTarget(), s.overworld().getWorldBorder().getCenterX(), s.overworld().getWorldBorder().getCenterZ()
			});
			if (border[0] != 151 || border[1] != x + 0.5 || border[2] != z + 0.5) {
				throw new AssertionError("the world border should sit on the 151-wide square around " + x + "," + z + " but is " + border[0] + " wide around " + border[1] + "," + border[2]);
			}

			server.runCommand("execute in minecraft:the_nether run tp @a " + (Math.floorDiv(x, 8) + 20) + " 80 " + (Math.floorDiv(z, 8) + 20)
				+ " facing " + Math.floorDiv(x, 8) + " 60 " + Math.floorDiv(z, 8));
			context.waitTicks(60);
			world.getConnection().waitForChunksRender();
			context.waitTicks(100);
			shot(context, "05-nether-side-151-from-inside");

			// The interface: banner for a step, banner for a finished advancement, the list, the pause menu button.
			context.runOnClient(client -> client.gui.hud.toggle());
			server.runCommand("execute in minecraft:overworld run tp @a " + (x + 30) + " " + (y + 40) + " " + (z + 30) + " facing " + x + " " + y + " " + z);
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			server.runCommand("advancement grant @a only minecraft:husbandry/balanced_diet apple");
			server.runCommand("advancement grant @a only minecraft:husbandry/balanced_diet bread");
			context.waitTicks(30);
			shot(context, "06-banner-step");
			context.waitTicks(80);
			server.runCommand("advancement grant @a only minecraft:story/enter_the_nether");
			context.waitTicks(30);
			shot(context, "07-banner-complete");
			server.runCommand("advancement grant @a only minecraft:adventure/adventuring_time minecraft:plains");
			server.runCommand("advancement grant @a only minecraft:story/mine_stone");
			context.waitTicks(20);
			context.runOnClient(client -> {
				dev.eyw.client.ClientPrefs prefs = dev.eyw.client.ClientPrefs.get();
				prefs.pinned.clear();
				prefs.pinned.add("minecraft:husbandry/balanced_diet");
				prefs.pinned.add("minecraft:story/mine_diamond");
				prefs.hints = false;
				prefs.sort = "POINTS";
				client.gui.setScreen(new dev.eyw.client.EywScreen(null));
			});
			context.waitTicks(30);
			shot(context, "08-list");
			context.runOnClient(client -> client.gui.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
			context.waitTicks(10);
			shot(context, "09-pause-menu");
			context.runOnClient(client -> client.gui.setScreen(null));
			context.waitTicks(10);
			shot(context, "10-goals");
			// The flash and confetti run on the wall clock, so these catch whatever moment the screenshot lands on.
			context.waitTicks(100);
			server.runCommand("eyw add 1");
			context.waitTicks(3);
			shot(context, "11-pulse-small");
			context.waitTicks(60);
			server.runCommand("eyw add 50");
			context.waitTicks(3);
			shot(context, "12-pulse-big");

			// The ending. Earning the last reachable advancement, as a player, must send the call by itself.
			context.waitTicks(100);
			context.runOnClient(client -> {
				dev.eyw.client.ClientPrefs.get().pinned.clear();
				dev.eyw.client.ClientPrefs.get().pinned.add("minecraft:nether/all_effects");
			});
			server.runCommand("gamemode creative @a");
			server.runCommand("execute as @a run eyw finish");
			context.waitTicks(40);
			String called = server.computeOnServer(s -> Runtime.state(s).stage().name());
			if (!called.equals("CALLED")) {
				throw new AssertionError("earning everything in reach should send the call home, but the ending is " + called);
			}
			int[] lectern = server.computeOnServer(s -> {
				BlockPos at = dev.eyw.Homecoming.home(s, Runtime.state(s));
				return new int[] {at.getX(), at.getY(), at.getZ()};
			});
			server.runCommand("tp @a " + (lectern[0] + 24) + " " + (lectern[1] + 8) + " " + (lectern[2] + 18) + " facing " + lectern[0] + " " + (lectern[1] + 12) + " " + lectern[2]);
			context.waitTicks(40);
			world.getConnection().waitForChunksRender();
			context.waitTicks(60);
			shot(context, "13-home-call");
			context.runOnClient(client -> {
				dev.eyw.client.EywScreen list = new dev.eyw.client.EywScreen(null);
				client.gui.setScreen(list);
			});
			context.waitTicks(30);
			context.runOnClient(client -> client.gui.screen().mouseScrolled(0, 0, 0, -100000));
			context.waitTicks(5);
			shot(context, "14-home-list");
			context.runOnClient(client -> client.gui.setScreen(null));
			server.runCommand("tp @a " + (lectern[0] + 2) + " " + lectern[1] + " " + lectern[2] + " facing " + lectern[0] + " " + lectern[1] + " " + lectern[2]);
			context.waitTicks(40);
			String returned = server.computeOnServer(s -> Runtime.state(s).stage().name() + " " + s.getPlayerList().getPlayers().getFirst().getAdvancements()
				.getOrStartProgress(s.getAdvancements().get(dev.eyw.Homecoming.ADVANCEMENT)).isDone());
			if (!returned.equals("RETURNED true")) {
				throw new AssertionError("standing by the first block should complete the return and earn the advancement, but: " + returned);
			}
			shot(context, "15-home-returned");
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
