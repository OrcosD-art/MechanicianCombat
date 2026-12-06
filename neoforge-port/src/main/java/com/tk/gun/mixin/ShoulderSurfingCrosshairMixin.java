package com.tk.gun.mixin;

import com.tk.gun.TkGun;
import com.tk.gun.client.HelmetClientState;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hide ShoulderSurfing's vanilla-style static crosshair while holding the gun. */
@Mixin(targets = "com.github.exopandora.shouldersurfing.client.CrosshairRenderer")
public abstract class ShoulderSurfingCrosshairMixin {
	@Inject(method = "doRenderCrosshair", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$hideShoulderCrosshair(CallbackInfoReturnable<Boolean> cir) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null && TkGun.holdingGun(client.player)
				&& !TkGun.isMeleeWeapon(client.player)
				&& (HelmetClientState.isVisorOccluded(client.player)
						|| com.tk.gun.client.GunClientState.isMortar(
								client.player.getId()))) {
			cir.setReturnValue(false);
		}
	}
}

