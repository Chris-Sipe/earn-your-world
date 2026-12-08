package dev.eyw.mixin;

import dev.eyw.Runtime;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.border.WorldBorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Vanilla only spawns mobs in chunks that lie wholly inside the world border. The border of an Earn Your World run is
 * smaller than a chunk for a long time and rarely lines up with chunk edges, so here a chunk only has to touch it.
 * {@link NaturalSpawnerMixin} keeps the individual spawn positions inside the border.
 */
@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
	@Redirect(method = "canSpawnEntitiesInChunk",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/border/WorldBorder;isWithinBounds(Lnet/minecraft/world/level/ChunkPos;)Z"))
	private boolean eyw$chunkTouchesBorder(final WorldBorder border, final ChunkPos pos) {
		if (Runtime.snapshot() == null) {
			return border.isWithinBounds(pos);
		}
		return dev.eyw.Border.touches(border, pos);
	}
}
