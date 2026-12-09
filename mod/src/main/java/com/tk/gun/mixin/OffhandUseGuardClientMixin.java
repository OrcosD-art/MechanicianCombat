package com.tk.gun.mixin;

import com.tk.gun.TkGun;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-side interaction routing for offhand heavy cannons:
 * - While heavy cannon stance is active, pass main-hand item/block interactions
 *   so right-click seamlessly falls through to the offhand cannon's aim action.
 * - While stowed, pass offhand interactions so the stowed cannon never triggers.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class OffhandUseGuardClientMixin {
	@Inject(method = "method_2919(Lnet/minecraft/class_1657;Lnet/minecraft/class_1268;)Lnet/minecraft/class_1269;",
			at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$routeHeavyCannonItemUse(PlayerEntity player, Hand hand,
														   CallbackInfoReturnable<ActionResult> cir) {
		if (hand == Hand.MAIN_HAND && TkGun.isHeavyGunActive(player)) {
			cir.setReturnValue(ActionResult.PASS);
			return;
		}
		if (hand == Hand.OFF_HAND
				&& TkGun.isHeavyCannon(player.getOffHandStack())
				&& !TkGun.isHeavyGunActive(player)) {
			cir.setReturnValue(ActionResult.PASS);
		}
	}

	@Inject(method = "method_2896(Lnet/minecraft/class_746;Lnet/minecraft/class_1268;Lnet/minecraft/class_3965;)Lnet/minecraft/class_1269;",
			at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$routeHeavyCannonBlockUse(ClientPlayerEntity player,
															Hand hand,
															BlockHitResult hitResult,
															CallbackInfoReturnable<ActionResult> cir) {
		if (hand == Hand.MAIN_HAND && TkGun.isHeavyGunActive(player)) {
			cir.setReturnValue(ActionResult.PASS);
			return;
		}
		if (hand == Hand.OFF_HAND
				&& TkGun.isHeavyCannon(player.getOffHandStack())
				&& !TkGun.isHeavyGunActive(player)) {
			cir.setReturnValue(ActionResult.PASS);
		}
	}
}
