package com.tk.gun.mixin;

import com.tk.gun.client.rig.BowgunPlayerAnimatorPose;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies evaluated GeckoLib player poses directly to vanilla
 * {@link PlayerEntityModel} parts after vanilla setupAnim, eliminating the
 * PlayerAnimator dependency while keeping vanilla skin, mechanician armor, and
 * third-party feature layers intact.
 *
 * <p>Priority 1500 ensures active weapon/skill poses remain authoritative even
 * if optional mods using PlayerAnimator (e.g. Better Combat) are also present.
 */
@Mixin(value = PlayerEntityModel.class, priority = 1500)
public abstract class PlayerModelPoseMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
			at = @At("HEAD"))
	private void mechaniciancombat$resetPivotsBeforeSetup(
			LivingEntity entity, float limbAngle, float limbDistance,
			float animationProgress, float headYaw, float headPitch,
			CallbackInfo ci) {
		if (!(entity instanceof AbstractClientPlayerEntity player)
				|| !BowgunPlayerAnimatorPose.isInPlayerRender(player.getId())) {
			return;
		}
		PlayerEntityModel<?> model = (PlayerEntityModel<?>) (Object) this;
		// Vanilla setupAnim does not reset pivotX/pivotZ on body/arms/legs;
		// reset to rest transform first so prior-frame GeckoLib offsets never leak.
		model.head.resetTransform();
		model.body.resetTransform();
		model.leftArm.resetTransform();
		model.rightArm.resetTransform();
		model.leftLeg.resetTransform();
		model.rightLeg.resetTransform();
	}

	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
			at = @At("TAIL"))
	private void mechaniciancombat$applyGeckoPlayerPose(
			LivingEntity entity, float limbAngle, float limbDistance,
			float animationProgress, float headYaw, float headPitch,
			CallbackInfo ci) {
		if (!(entity instanceof AbstractClientPlayerEntity player)
				|| !BowgunPlayerAnimatorPose.isInPlayerRender(player.getId())) {
			return;
		}
		BowgunPlayerAnimatorPose.applyToModel(
				player, (PlayerEntityModel<?>) (Object) this);
	}
}
