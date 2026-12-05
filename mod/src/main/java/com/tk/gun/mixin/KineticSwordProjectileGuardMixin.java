package com.tk.gun.mixin;

import com.tk.gun.TkGunServer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents external projectiles from colliding during sword special branches. */
@Mixin(ProjectileEntity.class)
public abstract class KineticSwordProjectileGuardMixin {
	@Inject(method = "method_26958(Lnet/minecraft/class_1297;)Z",
			at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$ignoreSwordSpecialPlayer(
			Entity target, CallbackInfoReturnable<Boolean> cir) {
		if (!(target instanceof ServerPlayerEntity player)) {
			return;
		}
		ProjectileEntity projectile = (ProjectileEntity) (Object) this;
		if (TkGunServer.shouldProjectileIgnoreSwordSpecialPlayer(
				player, projectile)) {
			cir.setReturnValue(false);
		}
	}
}
