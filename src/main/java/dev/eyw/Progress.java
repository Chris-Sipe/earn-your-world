package dev.eyw;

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
		if (state == null || display == null || !state.markAwarded(holder.id())) {
			return;
		}

		EywConfig config = EywConfig.get();
		int blocks = blocksFor(display);
		String tier = display.hidden() ? "hidden" : display.type().getSerializedName();

		setPoints(server, state, state.points() + blocks);
		if (config.announce && blocks != 0) {
			int side = config.sideFor(state.points());
			server.getPlayerList()
				.broadcastSystemMessage(
					Component.literal("+" + blocks + (blocks == 1 ? " block" : " blocks"))
						.withStyle(ChatFormatting.GREEN)
						.append(Component.literal(" (" + tier + ") — world is now " + side + "×" + side).withStyle(ChatFormatting.GRAY)),
					false
				);
		}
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
		state.setPoints(points);
		Runtime.publish(state);
		Revealer.markAllDirty();
	}

	private Progress() {
	}
}
