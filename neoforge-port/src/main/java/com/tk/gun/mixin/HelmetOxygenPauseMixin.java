package com.tk.gun.mixin;

import com.tk.gun.ArmorHelmetController;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Pauses underwater oxygen countdown while the Mechanician helmet visor is closed.
 * Surfacing still recovers air normally, and opening the visor resumes countdown
 * from the paused oxygen value.
 */
@Mixin(LivingEntity.class)
public abstract class HelmetOxygenPauseMixin {
	@Inject(method = "method_6130(I)I", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$pauseAirSupplyWhenHelmetClosed(
			int air, CallbackInfoReturnable<Integer> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self instanceof PlayerEntity player
				&& ArmorHelmetController.isHelmetClosed(player)) {
			// Freeze air at current value (clamping negative drowning counter to 0)
			// so neither bubbles nor drowning ticks advance while visor is sealed.
			cir.setReturnValue(Math.max(0, air));
		}
	}
}
