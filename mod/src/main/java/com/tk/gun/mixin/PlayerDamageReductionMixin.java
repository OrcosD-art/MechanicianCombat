package com.tk.gun.mixin;

import com.tk.gun.ArmorDamageReduction;
import com.tk.gun.TkGunServer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Scales the fully calculated damage before absorption and health loss. */
@Mixin(LivingEntity.class)
public abstract class PlayerDamageReductionMixin {
	@Inject(method = "method_6005", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$cancelDodgeDashKnockback(
			double strength, double x, double z, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayerEntity player
				&& TkGunServer.isDodgeOrDashKnockbackImmune(player)) {
			ci.cancel();
		}
	}

	@ModifyVariable(method = "method_6074", at = @At("HEAD"),
			argsOnly = true, index = 2)
	private float mechaniciancombat$reduceThunderHammerExChargeDamage(
			float amount) {
		if (!((Object) this instanceof ServerPlayerEntity player)) {
			return amount;
		}
		return TkGunServer.applyThunderHammerExChargeDamageReduction(
				player, amount);
	}

	@Inject(method = "method_6036", at = @At("RETURN"), cancellable = true)
	private void mechaniciancombat$applySuitDamageReduction(
			DamageSource source, float amount,
			CallbackInfoReturnable<Float> callback) {
		if ((Object) this instanceof ServerPlayerEntity player) {
			callback.setReturnValue(ArmorDamageReduction.applyIncoming(
					player, source, callback.getReturnValue()));
		}
	}
}
