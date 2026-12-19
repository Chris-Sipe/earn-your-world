package dev.eyw.mixin.client;

import dev.eyw.client.ShownCoords;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryPosition;
import net.minecraft.client.gui.components.debug.DebugFact;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(DebugEntryPosition.class)
public class DebugEntryPositionMixin {
	private static final String ADD_FACT =
		"Lnet/minecraft/client/gui/components/debug/DebugScreenDisplayer;addFactToGroup(Lnet/minecraft/client/gui/components/debug/DebugGroup;Ljava/lang/String;Ljava/util/function/Consumer;)V";

	// The first two facts (XYZ and Block) count from the first block; the true block position follows in brackets.
	@ModifyArg(method = "display", at = @At(value = "INVOKE", target = ADD_FACT, ordinal = 0), index = 2)
	private Consumer<DebugFact> eyw$xyzFromHome(final Consumer<DebugFact> vanilla) {
		Minecraft minecraft = Minecraft.getInstance();
		Entity entity = minecraft.getCameraEntity();
		if (entity == null || minecraft.level == null) {
			return vanilla;
		}
		return fact -> ShownCoords.xyz(fact, minecraft.level.dimension(), entity.getX(), entity.getY(), entity.getZ());
	}

	@ModifyArg(method = "display", at = @At(value = "INVOKE", target = ADD_FACT, ordinal = 1), index = 2)
	private Consumer<DebugFact> eyw$blockFromHome(final Consumer<DebugFact> vanilla) {
		Minecraft minecraft = Minecraft.getInstance();
		Entity entity = minecraft.getCameraEntity();
		if (entity == null || minecraft.level == null) {
			return vanilla;
		}
		return fact -> ShownCoords.block(fact, minecraft.level.dimension(), entity.getX(), entity.getY(), entity.getZ());
	}
}
