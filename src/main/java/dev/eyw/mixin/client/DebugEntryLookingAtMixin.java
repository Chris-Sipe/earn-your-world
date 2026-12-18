package dev.eyw.mixin.client;

import dev.eyw.client.ShownCoords;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryLookingAt;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(DebugEntryLookingAt.DebugEntryLookingAtState.class)
public class DebugEntryLookingAtMixin {
	// "Targeted Block" and "Targeted Fluid" count from the first block too, or they would disagree with the line above.
	@Redirect(method = "extractInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;getX()I"))
	private int eyw$shownX(final BlockPos pos) {
		Minecraft minecraft = Minecraft.getInstance();
		return pos.getX() - (minecraft.level == null ? 0 : ShownCoords.offsetX(minecraft.level.dimension()));
	}

	@Redirect(method = "extractInfo", at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;getZ()I"))
	private int eyw$shownZ(final BlockPos pos) {
		Minecraft minecraft = Minecraft.getInstance();
		return pos.getZ() - (minecraft.level == null ? 0 : ShownCoords.offsetZ(minecraft.level.dimension()));
	}
}
