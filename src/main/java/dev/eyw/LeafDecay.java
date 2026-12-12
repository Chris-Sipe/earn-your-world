package dev.eyw;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lets leaves decay whose log was never revealed.
 *
 * <p>A tree cut in two by the edge keeps the leaf distances it was generated with, so leaves next to a log that is
 * still hidden believe they are attached. The game only recounts a leaf when a neighbour changes, and those leaves
 * hold up every leaf around them. So when a player breaks a log, every leaf it could have supported recounts.
 */
public final class LeafDecay {
	/** A log supports leaves up to six steps away. */
	private static final int RANGE = 6;

	public static void register() {
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel serverLevel && Runtime.snapshot() != null && state.is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY)) {
				refresh(serverLevel, pos);
			}
		});
	}

	public static void refresh(final ServerLevel level, final BlockPos centre) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int dy = -RANGE; dy <= RANGE; dy++) {
			for (int dz = -RANGE; dz <= RANGE; dz++) {
				for (int dx = -RANGE; dx <= RANGE; dx++) {
					if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > RANGE) {
						continue;
					}
					pos.setWithOffset(centre, dx, dy, dz);
					if (!level.isLoaded(pos)) {
						continue;
					}
					BlockState state = level.getBlockState(pos);
					if (state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) {
						level.scheduleTick(pos.immutable(), state.getBlock(), 1);
					}
				}
			}
		}
	}

	private LeafDecay() {
	}
}
