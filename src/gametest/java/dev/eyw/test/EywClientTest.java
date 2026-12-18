package dev.eyw.test;

import com.mojang.blaze3d.platform.InputConstants;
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

			// F3 counts from the first block: it is 0, 0 here and in the Nether, and the End is left alone.
			String f3Lines = context.computeOnClient(client -> {
				int nx = dev.eyw.client.ShownCoords.offsetX(net.minecraft.world.level.Level.NETHER);
				int nz = dev.eyw.client.ShownCoords.offsetZ(net.minecraft.world.level.Level.NETHER);
				int ex = dev.eyw.client.ShownCoords.offsetX(net.minecraft.world.level.Level.END);
				if (nx != Math.floorDiv(x, 8) || nz != Math.floorDiv(z, 8) || ex != 0) {
					throw new AssertionError("Nether offset should be the centre / 8 and the End's 0, got " + nx + " " + nz + " and " + ex);
				}
				return String.join("|", dev.eyw.client.ShownCoords.positionLines(net.minecraft.world.level.Level.OVERWORLD, x + 0.5, 70, z + 0.5));
			});
			String wanted = "XYZ: 0.500 / 70.00000 / 0.500|Block: 0 70 0" + (x == 0 && z == 0 ? "" : " (true " + x + " 70 " + z + ")");
			if (!f3Lines.equals(wanted)) {
				throw new AssertionError("F3 at the first block should read \"" + wanted + "\", got \"" + f3Lines + "\"");
			}
			context.runOnClient(client -> client.debugEntries.setOverlayVisible(true));
			context.waitTicks(5);
			shot(context, "01b-f3-from-home");
			context.runOnClient(client -> client.debugEntries.setOverlayVisible(false));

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
			// The scroll bar is the game's own, and is dragged like it: press on the handle, pull down, let go.
			double[] handle = context.computeOnClient(client -> {
				dev.eyw.client.EywScreen list = (dev.eyw.client.EywScreen)client.gui.screen();
				double scale = client.getWindow().getScreenWidth() / (double)client.getWindow().getGuiScaledWidth();
				return new double[] {(list.scrollBarX() + 3) * scale, (list.scrollBarY() + 8) * scale, scale};
			});
			context.getInput().setCursorPos(handle[0], handle[1]);
			context.waitTicks(2);
			context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(2);
			context.getInput().moveCursor(0, 40 * handle[2]);
			context.waitTicks(2);
			context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(2);
			double dragged = context.computeOnClient(client -> ((dev.eyw.client.EywScreen)client.gui.screen()).scrollAmount());
			if (dragged < 40) {
				throw new AssertionError("dragging the scroll bar's handle down should scroll the list, but it is at " + dragged);
			}
			shot(context, "08b-list-dragged");
			context.getInput().moveCursor(0, 40 * handle[2]);
			context.waitTicks(2);
			if (context.computeOnClient(client -> ((dev.eyw.client.EywScreen)client.gui.screen()).scrollAmount()) != dragged) {
				throw new AssertionError("the list should stop following the pointer once the button is let go");
			}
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

			// The poem as a preview: played to the end and "Let the edge go" confirmed, it must tell the server nothing.
			server.runCommand("execute as @a run eyw poem");
			context.waitTicks(140);
			shot(context, "16-poem-scroll");
			hurry(context, 300);
			shot(context, "17-poem-choice");
			// Two buttons: Tab twice reaches the second, Enter presses it.
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(10);
			shot(context, "18-poem-confirm");
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(10);
			if (context.computeOnClient(client -> client.gui.screen() != null)) {
				throw new AssertionError("confirming the opening should close the screen at once, with no more words");
			}
			String afterPreview = server.computeOnServer(s -> Runtime.state(s).stage().name());
			if (!afterPreview.equals("RETURNED")) {
				throw new AssertionError("a preview must change nothing, but the ending is now: " + afterPreview);
			}

			// For real: using the lectern opens the poem, and keeping is one button, with nothing to type.
			server.runCommand("tp @a " + (lectern[0] + 2.5) + " " + lectern[1] + " " + (lectern[2] + 0.5) + " 90 29");
			context.waitTicks(20);
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(20);
			if (!context.computeOnClient(client -> client.gui.screen() instanceof dev.eyw.client.PoemScreen)) {
				throw new AssertionError("using the lectern should open the poem, not " + context.computeOnClient(client -> String.valueOf(client.gui.screen())));
			}
			hurry(context, 300);
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(20);
			String kept = server.computeOnServer(s -> Runtime.state(s).stage().name());
			if (!kept.equals("KEPT")) {
				throw new AssertionError("the Keep button should keep the world, but the ending is: " + kept);
			}
			shot(context, "19-poem-kept-words");
			context.waitTicks(470);
			if (context.computeOnClient(client -> client.gui.screen() != null)) {
				throw new AssertionError("the screen should close by itself after the keeping words");
			}

			// Coming back after keeping: no poem, only the menu, there at once.
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(10);
			shot(context, "20-menu-kept");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(10);
			String afterEscape = server.computeOnServer(s -> Runtime.state(s).stage().name());
			if (!afterEscape.equals("KEPT") || context.computeOnClient(client -> client.gui.screen() != null)) {
				throw new AssertionError("Escape should leave the menu with nothing changed, but: " + afterEscape);
			}

			// Letting the edge go from the menu: asked once more, then the screen is gone and the world is opening.
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(10);
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			if (!server.computeOnServer(s -> Runtime.state(s).stage().name()).equals("KEPT")) {
				throw new AssertionError("one press must not open the world: it is asked once more");
			}
			context.getInput().pressKey(InputConstants.KEY_TAB);
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(25);
			String opened = server.computeOnServer(s -> Runtime.state(s).stage().name()) + " " + context.computeOnClient(client -> client.gui.screen() == null)
				+ " " + context.computeOnClient(client -> dev.eyw.client.ClientState.banners.stream().anyMatch(shown -> shown.banner.blocks() == dev.eyw.net.Payloads.Banner.WHOLE_WORLD));
			if (!opened.equals("OPENED true true")) {
				throw new AssertionError("confirming should open the world, close the screen and show the unlock banner (OPENED true true), but: " + opened);
			}
			shot(context, "21-world-unlocked");
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(10);
			shot(context, "22-menu-opened");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
		}
	}

	/** Holds Space, which hurries the poem along, for this many ticks. */
	private static void hurry(final ClientGameTestContext context, final int ticks) {
		context.getInput().holdKey(InputConstants.KEY_SPACE);
		context.waitTicks(ticks);
		context.getInput().releaseKey(InputConstants.KEY_SPACE);
		context.waitTicks(30);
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
