package dev.eyw.mixin;

import dev.eyw.VerifiedSeeds;
import java.util.OptionalLong;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldOptions.class)
public class WorldOptionsMixin {
	// The game asks for a random seed only when the player did not type one. A typed seed never comes through here.
	@Inject(method = "randomSeed", at = @At("HEAD"), cancellable = true)
	private static void eyw$verifiedSeed(final CallbackInfoReturnable<Long> cir) {
		OptionalLong seed = VerifiedSeeds.pick();
		if (seed.isPresent()) {
			cir.setReturnValue(seed.getAsLong());
		}
	}
}
