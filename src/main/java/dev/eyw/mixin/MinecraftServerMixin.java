package dev.eyw.mixin;

import dev.eyw.EywConfig;
import dev.eyw.SpawnPicker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.storage.ServerLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {
	// setInitialSpawn runs only when a world is first created, which makes it the switch for "this is one of our worlds".
	@Inject(method = "setInitialSpawn", at = @At("HEAD"), cancellable = true)
	private static void eyw$pickCentre(
		final ServerLevel level,
		final ServerLevelData levelData,
		final boolean spawnBonusChest,
		final boolean isDebug,
		final LevelLoadListener levelLoadListener,
		final CallbackInfo ci
	) {
		if (!isDebug && EywConfig.get().enabled) {
			SpawnPicker.setUpNewWorld(level, levelData);
			ci.cancel();
		}
	}
}
