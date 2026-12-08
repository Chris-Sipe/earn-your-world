package dev.eyw.mixin;

import dev.eyw.Runtime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla never spawns a mob within 24 blocks of the world spawn. An Earn Your World run starts on the world spawn and
 * stays inside that radius for a long time, so nothing would ever spawn on the surface. In these worlds only the
 * distance to the nearest player counts.
 */
@Mixin(NaturalSpawner.class)
abstract class NaturalSpawnerMixin {
	@Inject(method = "isRightDistanceToPlayerAndSpawnPoint", at = @At("HEAD"), cancellable = true)
	private static void eyw$ignoreWorldSpawn(final ServerLevel level, final ChunkAccess chunk, final BlockPos.MutableBlockPos pos,
			final double nearestPlayerDistanceSqr, final CallbackInfoReturnable<Boolean> cir) {
		if (Runtime.snapshot() == null) {
			return;
		}
		if (nearestPlayerDistanceSqr <= 576.0 || !level.getWorldBorder().isWithinBounds(pos)) {
			cir.setReturnValue(false);
			return;
		}
		ChunkPos chunkPos = ChunkPos.containing(pos);
		cir.setReturnValue(chunkPos.equals(chunk.getPos()) || level.canSpawnEntitiesInChunk(chunkPos));
	}
}
