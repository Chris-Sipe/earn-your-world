package dev.eyw.mixin.client;

import dev.eyw.client.ShownCoords;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryLookingAt;
import net.minecraft.client.gui.components.debug.DebugFact;
import net.minecraft.client.gui.components.debug.DebugGroup;
import net.minecraft.client.gui.components.debug.DebugScreenDisplayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(DebugEntryLookingAt.DebugEntryLookingAtState.class)
public class DebugEntryLookingAtMixin {
	// The targeted block's and fluid's "Coordinates" count from the first block too, or they would disagree with the position above.
	@Redirect(
		method = "extractInfo",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/gui/components/debug/DebugScreenDisplayer;addFactToGroup(Lnet/minecraft/client/gui/components/debug/DebugGroup;Ljava/lang/String;Ljava/util/function/Consumer;)V",
			ordinal = 0
		)
	)
	private void eyw$shownCoordinates(
		final DebugScreenDisplayer displayer, final DebugGroup group, final String name, final Consumer<DebugFact> vanilla,
		final DebugScreenDisplayer sameDisplayer, final List<String> result, final Level level, final BlockPos pos
	) {
		Minecraft minecraft = Minecraft.getInstance();
		int x = pos.getX() - (minecraft.level == null ? 0 : ShownCoords.offsetX(minecraft.level.dimension()));
		int z = pos.getZ() - (minecraft.level == null ? 0 : ShownCoords.offsetZ(minecraft.level.dimension()));
		displayer.addFactToGroup(group, name, fact -> fact.value(x).text(", ").value(pos.getY()).text(", ").value(z));
	}
}
