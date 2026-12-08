package dev.eyw.mixin;

import dev.eyw.Progress;
import dev.eyw.net.Sync;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerAdvancements.class)
public class PlayerAdvancementsMixin {
	@Shadow
	private ServerPlayer player;

	// Vanilla grants rewards exactly once, at the moment an advancement goes from incomplete to complete.
	@Inject(method = "award", at = @At(value = "INVOKE", target = "Lnet/minecraft/advancements/AdvancementRewards;grant(Lnet/minecraft/server/level/ServerPlayer;)V"))
	private void eyw$onAdvancementDone(final AdvancementHolder holder, final String criterion, final CallbackInfoReturnable<Boolean> cir) {
		Progress.onAdvancementDone(this.player, holder);
	}

	@Inject(method = "award", at = @At("RETURN"))
	private void eyw$onCriterionDone(final AdvancementHolder holder, final String criterion, final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValue()) {
			Sync.criterionDone(this.player, holder);
		}
	}
}
