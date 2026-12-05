package com.tk.gun.mixin;

import com.tk.gun.client.ThunderHammerExAimController;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Prevents mouse look events from bypassing the shared melee yaw budget. */
@Mixin(Entity.class)
public abstract class EntityMeleeTurnLimitMixin {
	@Inject(method = "method_5872", at = @At("TAIL"), remap = false)
	private void mechaniciancombat$limitMeleeLookChange(
			double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
		if ((Object) this instanceof ClientPlayerEntity player) {
			ThunderHammerExAimController.clampAfterLookChange(player);
		}
	}
}
