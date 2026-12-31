package com.tk.gun.mixin;

import com.tk.gun.TkGunServer;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs banner resurrection only after vanilla main-hand/offhand totems have
 * declined the lethal hit. Chest module resurrection resolves earlier.
 */
@Mixin(ServerPlayerEntity.class)
public abstract class LivingEntityBannerTotemMixin {
	@Inject(method = "method_6078(Lnet/minecraft/class_1282;)V", at = @At("HEAD"),
			cancellable = true)
	private void mechaniciancombat$tryBannerTotem(DamageSource source,
			CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayerEntity player
				&& TkGunServer.tryUseBannerTotem(player, source)) {
			ci.cancel();
		}
	}
}
