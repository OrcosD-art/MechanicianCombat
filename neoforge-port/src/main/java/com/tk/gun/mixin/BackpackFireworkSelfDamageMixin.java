package com.tk.gun.mixin;

import com.tk.gun.CombatTargeting;
import com.tk.gun.item.BackpackFireworkData;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Prevents only marked backpack rockets from damaging their owner. */
@Mixin(FireworkRocketEntity.class)
public abstract class BackpackFireworkSelfDamageMixin {
	@Redirect(method = "method_5773",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/class_1937;method_8406(Lnet/minecraft/class_2394;DDDDDD)V"))
	private void mechaniciancombat$hideColdLaunchParticles(World world,
			ParticleEffect particle, double x, double y, double z,
			double velocityX, double velocityY, double velocityZ) {
		FireworkRocketEntity rocket = (FireworkRocketEntity) (Object) this;
		if (BackpackFireworkData.preventsSelfDamage(rocket.getStack())) {
			if (rocket.isSilent()
					|| BackpackFireworkData.isTntPayload(rocket.getStack())
					|| rocket.age < 3
					|| (rocket.age % 3) != 0
					|| world.getClosestPlayer(x, y, z, 3.5D, false) != null) {
				return;
			}
		}
		world.addParticle(particle, x, y, z,
				velocityX, velocityY, velocityZ);
	}

	@Inject(method = "method_7475", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$detonateTntMissile(CallbackInfo ci) {
		FireworkRocketEntity rocket = (FireworkRocketEntity) (Object) this;
		if (!BackpackFireworkData.isTntPayload(rocket.getStack())) {
			return;
		}
		if (rocket.getWorld() instanceof ServerWorld serverWorld) {
			com.tk.gun.TkGunServer.detonateBackpackTntMissile(serverWorld, rocket);
		}
		ci.cancel();
	}

	@Redirect(method = "method_7475",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/class_1309;method_5643(Lnet/minecraft/class_1282;F)Z"))
	private boolean mechaniciancombat$skipBackpackOwnerDamage(LivingEntity target, DamageSource source, float amount) {
		FireworkRocketEntity rocket = (FireworkRocketEntity) (Object) this;
		if (!CombatTargeting.isTargetable(target)) {
			return false;
		}
		if (BackpackFireworkData.preventsSelfDamage(rocket.getStack())
				&& CombatTargeting.isFriendlyTo(
						target, rocket.getOwner())) {
			return false;
		}
		boolean damaged = target.damage(source, amount);
		if (damaged
				&& BackpackFireworkData.preventsSelfDamage(rocket.getStack())
				&& rocket.getOwner() instanceof net.minecraft.server.network.ServerPlayerEntity owner) {
			com.tk.gun.TkGunServer.sendHitConfirmation(owner, true,
					net.minecraft.sound.SoundEvents.ITEM_TRIDENT_HIT.getId(),
					1.0F, 2.0F);
		}
		return damaged;
	}
}
