package dev.eyw.mixin.client;

import dev.eyw.client.ShownCoords;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugEntryPosition;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(DebugEntryPosition.class)
public class DebugEntryPositionMixin {
	// The first two lines (XYZ and Block) count from the first block; the true block position follows in brackets.
	@ModifyArg(
		method = "display",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/debug/DebugScreenDisplayer;addToGroup(Lnet/minecraft/resources/Identifier;Ljava/util/Collection;)V"),
		index = 1
	)
	private Collection<String> eyw$countFromHome(final Collection<String> lines) {
		Minecraft minecraft = Minecraft.getInstance();
		Entity entity = minecraft.getCameraEntity();
		if (entity == null || minecraft.level == null || lines.size() < 2) {
			return lines;
		}
		List<String> out = new ArrayList<>(ShownCoords.positionLines(minecraft.level.dimension(), entity.getX(), entity.getY(), entity.getZ()));
		out.addAll(List.copyOf(lines).subList(2, lines.size()));
		return out;
	}
}
