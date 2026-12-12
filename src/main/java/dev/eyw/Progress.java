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
		// In an opened world advancements are just advancements again: nothing grows and nothing is counted.
		if (state != null && !Runtime.limiting()) {
			return;
		}
		if (state == null || display == null) {
			return;
		}
		// The ending's own advancement marks a return, not a discovery: a banner for the player, no blocks, and no place in the world's count.
		if (holder.id().equals(Homecoming.ADVANCEMENT)) {
			Sync.advancementDone(server, player, holder, display, 0, EywConfig.get().sideFor(state.points()));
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
		Homecoming.check(server);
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
