package dev.eyw.mixin;

import dev.eyw.Region;
import dev.eyw.Runtime;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The edge of the world holds water and lava like a wall. Without this they pour off into the void, which looks
 * wrong and fills columns the mod has still to reveal. Every question the game asks about where a liquid may go,
 * down, sideways or when looking for the nearest drop, ends in this one method.
 */
@Mixin(FlowingFluid.class)
abstract class FlowingFluidMixin {
	@Inject(method = "canMaybePassThrough", at = @At("HEAD"), cancellable = true)
	private void eyw$stopAtTheEdge(final BlockGetter level, final BlockPos sourcePos, final BlockState sourceState, final Direction direction,
			final BlockPos testPos, final BlockState testState, final FluidState testFluidState, final CallbackInfoReturnable<Boolean> cir) {
		Runtime.Snapshot snapshot = Runtime.snapshot();
		// An opened world has no edge. Worlds the mod does not own have no snapshot.
		if (snapshot == null || snapshot.open() || !(level instanceof ServerLevel serverLevel)) {
			return;
		}
		Region region = Runtime.regionFor(serverLevel.dimension(), snapshot);
		if (region != null && !region.contains(testPos.getX(), testPos.getZ())) {
			cir.setReturnValue(false);
		}
	}
}
