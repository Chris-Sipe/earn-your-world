package dev.eyw;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import dev.eyw.net.Sync;

/**
 * The ending. When a world has earned everything it can reach, players are called back to the first block, where a
 * lectern offers a choice: keep the small world, or open it into ordinary Minecraft. Server thread only.
 */
public final class Homecoming {
	/** Earned by returning to the first block once the call has gone out. */
	public static final Identifier ADVANCEMENT = Identifier.fromNamespaceAndPath(EarnYourWorld.MOD_ID, "where_it_all_started");
	/** The one advancement no small world can hold: 7 km of overworld distance through the Nether. */
	public static final Identifier LAST = Identifier.withDefaultNamespace("nether/fast_travel");

	/** The two entries of the list's "The Way Home" section: worth no blocks and left out of the "x of y" count. */
	public static boolean outsideTheCount(final Identifier id) {
		return id.equals(ADVANCEMENT) || id.equals(LAST);
	}

	/** Horizontal blocks from the first column that count as having returned, at any height. */
	public static final int RETURN_RADIUS = 2;
	private static final String CRITERION = "returned";
	private static final int ARRIVAL_TICKS = 10;
	private static final int LECTERN_TICKS = 20;

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			EywState state = Runtime.state(server);
			if (state != null && state.stage().compareTo(EywState.Stage.RETURNED) >= 0) {
				grant(server, handler.getPlayer());
			}
		});
	}

	/** What the world still has to earn before the call: reachable, known to the table, and not one of the Way Home entries. */
	public static List<Identifier> waiting(final Feasibility.Report report, final EywState state) {
		List<Identifier> waiting = new ArrayList<>();
		for (Feasibility.Entry entry : report.entries()) {
			Identifier id = entry.id();
			if (entry.reachable() && !report.unchecked().contains(id) && !outsideTheCount(id) && !state.isAwarded(id)) {
				waiting.add(id);
			}
		}
		return waiting;
	}

	public static boolean finished(final Feasibility.Report report, final EywState state) {
		return waiting(report, state).isEmpty();
	}

	/** Sends the call if the world has just been finished, or was finished before the ending existed. */
	public static void check(final MinecraftServer server) {
		EywState state = Runtime.state(server);
		if (state != null && state.stage() == EywState.Stage.NONE) {
			check(server, state, Sync.report(server));
		}
	}

	public static void check(final MinecraftServer server, final EywState state, final Feasibility.Report report) {
		if (state.stage() == EywState.Stage.NONE && finished(report, state)) {
			call(server, state);
		}
	}

	/** The world is finished: light the way home. Does nothing once the call has gone out. */
	public static void call(final MinecraftServer server, final EywState state) {
		if (state.stage() != EywState.Stage.NONE) {
			return;
		}
		state.setStage(EywState.Stage.CALLED);
		HomeLectern.place(server.overworld(), state);
		Effects.called(server);
		Component line = Component.translatableWithFallback("eyw.home.call", "Everything this world holds is yours. Return to your first block.");
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Sync.hasMod(player)) {
				player.sendSystemMessage(line);
			}
		}
		EarnYourWorld.LOGGER.info("The world is finished; the call home has gone out");
		Sync.sendStatusToAll(server);
	}

	public static void tick(final MinecraftServer server) {
		EywState state = Runtime.state(server);
		if (state == null || state.stage() == EywState.Stage.NONE) {
			return;
		}
		if (server.getTickCount() % ARRIVAL_TICKS == 0) {
			lookForArrival(server, state);
		}
		if (server.getTickCount() % LECTERN_TICKS == 0) {
			HomeLectern.ensure(server.overworld(), state);
		}
	}

	/** The first player to stand by the first column completes the return for the whole world. */
	public static void lookForArrival(final MinecraftServer server, final EywState state) {
		if (state.stage() != EywState.Stage.CALLED) {
			return;
		}
		double reach = RETURN_RADIUS + 0.5;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level().dimension() == Level.OVERWORLD && !player.isSpectator()
				&& Math.abs(player.getX() - (state.centerX() + 0.5)) <= reach && Math.abs(player.getZ() - (state.centerZ() + 0.5)) <= reach) {
				state.setStage(EywState.Stage.RETURNED);
				HomeLectern.ensure(server.overworld(), state);
				for (ServerPlayer each : server.getPlayerList().getPlayers()) {
					grant(server, each);
				}
				EarnYourWorld.LOGGER.info("{} returned to where it all started", player.getName().getString());
				Sync.sendStatusToAll(server);
				return;
			}
		}
	}

	/** Back to before the call. Not possible once the world is open: hidden terrain cannot be hidden again. */
	public static void reset(final MinecraftServer server, final EywState state) {
		if (state.stage() == EywState.Stage.OPENED) {
			throw new IllegalStateException("This world has been opened. Hidden terrain cannot be hidden again.");
		}
		AdvancementHolder holder = server.getAdvancements().get(ADVANCEMENT);
		if (holder != null) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				player.getAdvancements().revoke(holder, CRITERION);
			}
		}
		HomeLectern.remove(server.overworld(), state);
		state.clearEnding();
		Sync.sendStatusToAll(server);
	}

	/** Where the lectern stands, or will stand: on top of whatever is highest in the first column. */
	public static BlockPos home(final MinecraftServer server, final EywState state) {
		ServerLevel overworld = server.overworld();
		if (state.lecternY() != Integer.MIN_VALUE) {
			return new BlockPos(state.centerX(), state.lecternY(), state.centerZ());
		}
		overworld.getChunk(state.centerX() >> 4, state.centerZ() >> 4);
		int top = overworld.getHeight(Heightmap.Types.WORLD_SURFACE, state.centerX(), state.centerZ());
		return new BlockPos(state.centerX(), Math.min(top, overworld.getMaxY()), state.centerZ());
	}

	private static void grant(final MinecraftServer server, final ServerPlayer player) {
		AdvancementHolder holder = server.getAdvancements().get(ADVANCEMENT);
		if (holder != null) {
			player.getAdvancements().award(holder, CRITERION);
		}
	}

	private Homecoming() {
	}
}
