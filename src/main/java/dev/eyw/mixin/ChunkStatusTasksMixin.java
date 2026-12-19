package dev.eyw.mixin;

import dev.eyw.Carver;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkStatusTasks.class)
public class ChunkStatusTasksMixin {
	@Inject(method = "light", at = @At("HEAD"))
	private static void eyw$carveBeforeLight(
		final WorldGenContext context,
		final ChunkStep step,
		final StaticCache2D<GenerationChunkHolder> chunks,
		final ChunkAccess chunk,
		final CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir
	) {
		Carver.carve(context.level(), context.lightEngine(), chunk, pos -> {
			if (pos.equals(chunk.getPos())) {
				return chunk;
			}
			return chunks.contains(pos.x(), pos.z()) ? chunks.get(pos.x(), pos.z()).getChunkIfPresentUnchecked(ChunkStatus.STRUCTURE_STARTS) : null;
		});
	}
}
