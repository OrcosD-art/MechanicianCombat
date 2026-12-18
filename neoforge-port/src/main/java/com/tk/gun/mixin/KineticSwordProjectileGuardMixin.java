package com.tk.gun.mixin;

import com.tk.gun.CombatTargeting;
import com.tk.gun.TkGunServer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents external projectiles from colliding during sword special branches
 *  and prevents backpack-launched projectiles from hitting friendly/non-targetable entities. */
@Mixin(ProjectileEntity.class)
public abstract class KineticSwordProjectileGuardMixin {
	@Inject(method = "method_26958(Lnet/minecraft/class_1297;)Z",
			at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$ignoreSwordSpecialPlayer(
			Entity target, CallbackInfoReturnable<Boolean> cir) {
		ProjectileEntity projectile = (ProjectileEntity) (Object) this;
		if (projectile.getCommandTags().contains(CombatTargeting.BACKPACK_PROJECTILE_TAG)
				&& (!CombatTargeting.isTargetable(target)
						|| CombatTargeting.isFriendlyTo(target, projectile.getOwner()))) {
			cir.setReturnValue(false);
			return;
		}
		if (!(target instanceof ServerPlayerEntity player)) {
			return;
		}
		if (TkGunServer.shouldProjectileIgnoreSwordSpecialPlayer(
				player, projectile)) {
			cir.setReturnValue(false);
		}
	}
}
