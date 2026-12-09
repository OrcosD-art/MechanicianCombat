package com.tk.gun.mixin;

import com.tk.gun.client.TkGunClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.Perspective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Heavy cannons have no first-person rig or animation; skip {@link Perspective#FIRST_PERSON}
 * cleanly when cycling F5 or when an external call tries to enter first person while
 * wielding a heavy cannon, redirecting straight to over-the-shoulder / third-person back.
 */
@Mixin(GameOptions.class)
public abstract class HeavyCannonPerspectiveGuardMixin {
	@Unique
	private boolean mechaniciancombat$redirectingPerspective;

	@Inject(method = "method_31043(Lnet/minecraft/class_5498;)V",
			at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$skipFirstPersonForHeavyCannon(
			Perspective perspective, CallbackInfo ci) {
		if (mechaniciancombat$redirectingPerspective
				|| perspective != Perspective.FIRST_PERSON) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (!TkGunClient.isHeavyCannonPerspectiveLocked(client)) {
			return;
		}
		ci.cancel();
		mechaniciancombat$redirectingPerspective = true;
		try {
			TkGunClient.redirectHeavyCannonFromFirstPerson(client);
		} finally {
			mechaniciancombat$redirectingPerspective = false;
		}
	}
}
