package dev.eyw.mixin.client;

import dev.eyw.EywConfig;
import dev.eyw.client.ClientState;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.multiplayer.ClientAdvancements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ClientAdvancements.class)
public class ClientAdvancementsMixin {
	// The banner already announces the advancement; the vanilla toast in the corner would say it twice.
	@Redirect(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/toasts/ToastManager;addToast(Lnet/minecraft/client/gui/components/toasts/Toast;)V"))
	private void eyw$replaceToast(final ToastManager manager, final Toast toast) {
		if (!ClientState.active() || !EywConfig.get().showBanner) {
			manager.addToast(toast);
		}
	}
}
