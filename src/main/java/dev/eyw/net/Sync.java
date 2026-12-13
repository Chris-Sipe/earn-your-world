package dev.eyw.net;

import dev.eyw.EywConfig;
import dev.eyw.EywState;
import dev.eyw.Homecoming;
import dev.eyw.Feasibility;
import dev.eyw.Progress;
import dev.eyw.Runtime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementRequirements;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.CriterionProgress;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/** Sends world size, banners and the advancement list to players whose client has the mod. Server thread only. */
public final class Sync {
	private static final int MAX_MISSING = 120;
	/** The feasibility report for the running world. The centre never moves, so it is worked out once per session. */
	private static Feasibility.@Nullable Report report;
	/** When each player was last sent the list, so a client cannot make the server build it many times a second. */
	private static final Map<java.util.UUID, Integer> LAST_ROWS = new HashMap<>();
	private static final int ROWS_MIN_TICKS = 5;

	public static void init() {
		Payloads.register();
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendStatus(server, handler.getPlayer()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.RequestRows.TYPE, (payload, context) -> sendRows(context.server(), context.player()));
		ServerPlayNetworking.registerGlobalReceiver(Payloads.SignPoem.TYPE, (payload, context) -> Homecoming.signFromScreen(context.server(), Runtime.state(context.server()), context.player(), payload));
	}

	public static void clear() {
		report = null;
		LAST_ROWS.clear();
	}

	/** Takes a report somebody else already paid for, so the list does not have to work it out again. */
	public static void remember(final Feasibility.Report known) {
		report = known;
	}

	/** Works the report out while the world is still loading, where a pause goes unnoticed, rather than on the first list request. */
	public static void prepare(final MinecraftServer server) {
		EywState state = Runtime.state(server);
		if (state != null && report == null) {
			report = Feasibility.analyse(server, state.centerX(), state.centerZ());
		}
	}

	/** The report for the running world, worked out now if nobody has needed it yet. */
	public static Feasibility.Report report(final MinecraftServer server) {
		EywState state = Runtime.state(server);
		if (report == null && state != null) {
			report = Feasibility.analyse(server, state.centerX(), state.centerZ());
		}
		return report;
	}

	/** True when this player's client shows banners itself, so chat lines about growth would only repeat them. */
	public static boolean hasMod(final ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, Payloads.Banner.TYPE);
	}

	public static void sendStatusToAll(final MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			sendStatus(server, player);
		}
	}

	public static void sendStatus(final MinecraftServer server, final ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Payloads.Status.TYPE)) {
			return;
		}
		EywState state = Runtime.state(server);
		if (state == null) {
			ServerPlayNetworking.send(player, new Payloads.Status(false, 0, 0, 0, 0, 1, 2, 0, 0, 0, 0));
			return;
		}
		int earned = state.awardedCount() - (state.isAwarded(Homecoming.LAST) ? 1 : 0);
		ServerPlayNetworking.send(
			player,
			new Payloads.Status(
				true, EywConfig.get().sideFor(state.points()), state.points(), earned, countedTotal(server), EywConfig.get().startSize, EywConfig.get().growEachSide ? 2 : 1,
				state.stage().ordinal(), state.centerX(), state.lecternY() == Integer.MIN_VALUE ? 0 : state.lecternY(), state.centerZ()
			)
		);
	}

	/** How many advancements the "x of y" readout counts: every shown one except the two of The Way Home. */
	public static int countedTotal(final MinecraftServer server) {
		int total = 0;
		for (AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
			if (holder.value().display().isPresent() && !Homecoming.outsideTheCount(holder.id())) {
				total++;
			}
		}
		return total;
	}

	/** An advancement was finished. {@code blocks} is 0 when it had already been counted for this world. */
	/** The banner for letting the edge go, for everyone online: the same one a growth gets, saying the whole world is unlocked. */
	public static void openedBanner(final MinecraftServer server) {
		AdvancementHolder holder = server.getAdvancements().get(dev.eyw.Homecoming.ADVANCEMENT);
		DisplayInfo display = holder == null ? null : holder.value().display().orElse(null);
		if (display == null) {
			return;
		}
		Payloads.Banner banner = new Payloads.Banner(display.icon(), net.minecraft.network.chat.Component.translatable("eyw.home.banner.opened"), Payloads.FRAME_CHALLENGE, true, 1, 1, Payloads.Banner.WHOLE_WORLD, 0);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (hasMod(player)) {
				ServerPlayNetworking.send(player, banner);
			}
		}
	}

	/** The banner for coming home, for the player who was just given the advancement. It moves no numbers. */
	public static void homeBanner(final ServerPlayer player, final DisplayInfo display) {
		if (hasMod(player)) {
			ServerPlayNetworking.send(player, new Payloads.Banner(display.icon(), display.title(), frame(display), true, 1, 1, Payloads.Banner.NO_BLOCKS, 0));
		}
	}

	public static void advancementDone(final MinecraftServer server, final ServerPlayer earner, final AdvancementHolder holder, final DisplayInfo display, final int blocks, final int side) {
		Payloads.Banner banner = new Payloads.Banner(display.icon(), display.title(), frame(display), true, 1, 1, blocks, side);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			// Growth is news for everyone; a repeat by a second player only concerns that player.
			if ((blocks != 0 || player == earner) && hasMod(player)) {
				ServerPlayNetworking.send(player, banner);
			}
		}
		sendStatusToAll(server);
	}

	/** One criterion of an advancement was met. Shows a progress banner when the advancement has several steps left. */
	public static void criterionDone(final ServerPlayer player, final AdvancementHolder holder) {
		DisplayInfo display = holder.value().display().orElse(null);
		if (display == null || !hasMod(player) || Runtime.state(player.level().getServer()) == null || !Runtime.limiting()) {
			return;
		}
		AdvancementProgress progress = player.getAdvancements().getOrStartProgress(holder);
		AdvancementRequirements requirements = holder.value().requirements();
		int total = requirements.size();
		if (total < 2 || progress.isDone()) {
			return;
		}
		int done = requirements.count(name -> isDone(progress, name));
		ServerPlayNetworking.send(player, new Payloads.Banner(display.icon(), display.title(), frame(display), false, done, total, 0, 0));
	}

	private static void sendRows(final MinecraftServer server, final ServerPlayer player) {
		EywState state = Runtime.state(server);
		if (state == null) {
			return;
		}
		int now = server.getTickCount();
		Integer last = LAST_ROWS.get(player.getUUID());
		if (last != null && now - last < ROWS_MIN_TICKS) {
			return;
		}
		LAST_ROWS.put(player.getUUID(), now);
		if (report == null) {
			report = Feasibility.analyse(server, state.centerX(), state.centerZ());
		}
		Map<Identifier, Feasibility.Entry> entries = new HashMap<>();
		for (Feasibility.Entry entry : report.entries()) {
			entries.put(entry.id(), entry);
		}

		List<Payloads.Row> rows = new ArrayList<>();
		for (AdvancementHolder holder : server.getAdvancements().getAllAdvancements()) {
			DisplayInfo display = holder.value().display().orElse(null);
			if (display == null) {
				continue;
			}
			AdvancementProgress progress = player.getAdvancements().getOrStartProgress(holder);
			AdvancementRequirements requirements = holder.value().requirements();
			List<String> missing = new ArrayList<>();
			// A requirement is a group of alternatives; one name is enough to tell the player what is left.
			for (List<String> group : requirements.requirements()) {
				if (!group.isEmpty() && group.stream().noneMatch(name -> isDone(progress, name)) && missing.size() < MAX_MISSING) {
					missing.add(group.getFirst());
				}
			}
			Feasibility.Entry entry = entries.get(holder.id());
			boolean checked0 = entry != null && !report.unchecked().contains(holder.id());
			boolean reachable0 = entry == null || entry.reachable();
			int needSide0 = entry == null || entry.need().side() == Feasibility.UNREACHABLE ? 0 : entry.need().side();
			String why0 = entry == null ? "" : entry.need().why();
			boolean home = Homecoming.outsideTheCount(holder.id());
			// The Way Home: no blocks, and the Nether one is simply waiting for the world to be opened.
			boolean reachable = home ? holder.id().equals(Homecoming.ADVANCEMENT) || state.stage() == EywState.Stage.OPENED : reachable0;
			boolean checked = home || checked0;
			int needSide = home ? 0 : needSide0;
			String why = !home ? why0 : reachable ? "" : "only in an open world";
			rows.add(new Payloads.Row(
				holder.id(), display.icon(), display.title(), display.description(), frame(display), display.hidden(), home ? 0 : Progress.blocksFor(display),
				state.isAwarded(holder.id()) || progress.isDone(),
				requirements.count(name -> isDone(progress, name)), requirements.size(), missing,
				needSide, reachable, checked, why, home ? Payloads.Row.GROUP_HOME : Payloads.Row.GROUP_NORMAL
			));
		}
		sendStatus(server, player);
		ServerPlayNetworking.send(player, new Payloads.Rows(rows));
	}

	private static boolean isDone(final AdvancementProgress progress, final String name) {
		CriterionProgress criterion = progress.getCriterion(name);
		return criterion != null && criterion.isDone();
	}

	private static int frame(final DisplayInfo display) {
		return display.type() == AdvancementType.CHALLENGE ? Payloads.FRAME_CHALLENGE : display.type() == AdvancementType.GOAL ? Payloads.FRAME_GOAL : Payloads.FRAME_TASK;
	}

	private Sync() {
	}
}
