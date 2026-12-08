package dev.eyw;

import dev.eyw.net.Sync;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Turns completed advancements into unlocked blocks. Server thread only. */
public final class Progress {
	public static void onAdvancementDone(final ServerPlayer player, final AdvancementHolder holder) {
		MinecraftServer server = player.level().getServer();
		EywState state = Runtime.state(server);
		// Advancements without display info are recipe unlocks and other bookkeeping, not achievements.
		DisplayInfo display = holder.value().display().orElse(null);
		if (state == null || display == null) {
			return;
		}
		if (!state.markAwarded(holder.id())) {
			// Another player already earned this one for the world: no growth, but this player still gets a banner.
			Sync.advancementDone(server, player, holder, display, 0, EywConfig.get().sideFor(state.points()));
			return;
		}

		EywConfig config = EywConfig.get();
		int blocks = blocksFor(display);
		String tier = display.hidden() ? "hidden" : display.type().getSerializedName();

		setPoints(server, state, state.points() + blocks);
		int side = config.sideFor(state.points());
		if (config.announce && blocks != 0) {
			Component line = Component.literal("+" + blocks + (blocks == 1 ? " block" : " blocks"))
				.withStyle(ChatFormatting.GREEN)
				.append(Component.literal(" (" + tier + ") — size " + config.sizeFor(state.points()) + " (" + side + "×" + side + ")").withStyle(ChatFormatting.GRAY));
			// Clients with the mod show this as a banner instead.
			for (ServerPlayer other : server.getPlayerList().getPlayers()) {
				if (!Sync.hasMod(other)) {
					other.sendSystemMessage(line);
				}
			}
			EarnYourWorld.LOGGER.info("{} earned {}: +{} ({}), world is now {} wide", player.getName().getString(), holder.id(), blocks, tier, side);
		}
		Sync.advancementDone(server, player, holder, display, blocks, side);
		keepGrowing(server);
	}

	/**
	 * If nothing left to earn fits in the world as it is, grows it to the nearest advancement that lies further out.
	 * This is what keeps every advancement on the map: earned blocks alone stop short of the far ones.
	 */
	public static void keepGrowing(final MinecraftServer server) {
		EywState state = Runtime.state(server);
		EywConfig config = EywConfig.get();
		if (state == null || !config.keepGrowing) {
			return;
		}
		int side = config.sideFor(state.points());
		int next = Feasibility.UNREACHABLE;
		for (Feasibility.Entry entry : Sync.report(server).entries()) {
			if (state.isAwarded(entry.id())) {
				continue;
			}
			if (entry.need().side() <= side) {
				return;
			}
			next = Math.min(next, entry.need().side());
		}
		if (next == Feasibility.UNREACHABLE) {
			return;
		}
		setPoints(server, state, config.pointsForSide(next));
		int grown = config.sideFor(state.points());
		server.getPlayerList().broadcastSystemMessage(
			Component.literal("Everything in reach is earned. The world grows to " + grown + "×" + grown + " to bring the next advancement in.").withStyle(ChatFormatting.GREEN),
			false
		);
		EarnYourWorld.LOGGER.info("Nothing left in reach; world grown to {} wide", grown);
	}

	/** Blocks awarded for an advancement. Hidden ones use their own tier whatever their frame. */
	public static int blocksFor(final DisplayInfo display) {
		EywConfig config = EywConfig.get();
		if (display.hidden()) {
			return config.hiddenBlocks;
		}
		return switch (display.type()) {
			case GOAL -> config.goalBlocks;
			case CHALLENGE -> config.challengeBlocks;
			default -> config.taskBlocks;
		};
	}

	public static void setPoints(final MinecraftServer server, final EywState state, final int points) {
		int before = state.points();
		state.setPoints(points);
		Runtime.publish(state);
		if (state.points() > before) {
			Effects.grew(server, state.points() - before);
		}
		Revealer.markAllDirty();
		Sync.sendStatusToAll(server);
	}

	private Progress() {
	}
}
