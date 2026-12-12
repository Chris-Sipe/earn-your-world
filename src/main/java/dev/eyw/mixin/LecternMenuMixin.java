package dev.eyw.mixin;

import dev.eyw.HomeLectern;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.LecternMenu;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The book of the ending stays on its lectern: the "Take Book" button does nothing for it. */
@Mixin(LecternMenu.class)
abstract class LecternMenuMixin {
	private static final int TAKE_BOOK = 3;

	@Shadow
	@Final
	private Container lectern;

	@Inject(method = "clickMenuButton", at = @At("HEAD"), cancellable = true)
	private void eyw$keepTheBook(final Player player, final int buttonId, final CallbackInfoReturnable<Boolean> cir) {
		if (buttonId == TAKE_BOOK && HomeLectern.isTheBook(this.lectern.getItem(0))) {
			cir.setReturnValue(false);
		}
	}
}
