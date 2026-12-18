package com.tk.gun.mixin;

import com.tk.gun.TkGun;
import com.tk.gun.client.GunClientState;
import com.tk.gun.client.SoulAnchorSkillClientState;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents Combat Roll from physically rolling while the gun state machine owns the dodge sequence. */
@Pseudo
@Mixin(targets = "net.combat_roll.internals.RollManager")
public abstract class CombatRollInputGuardMixin {
	@Inject(method = "isRollAvailable", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$guardDodgeSequence(PlayerEntity player,
										  CallbackInfoReturnable<Boolean> cir) {
		if (!(player instanceof ClientPlayerEntity)) {
			return;
		}
		if (com.tk.gun.item.MechanicianUndersuitItem
				.isWearingFullSet(player) || TkGun.holdingGun(player)) {
			// Mod dodge is merged onto the sprint key; suppress Combat Roll's
			// separate roll trigger while wearing full armor or holding a mod weapon.
			cir.setReturnValue(false);
			return;
		}
		boolean holdingGun = TkGun.holdingGun(player);
		if (holdingGun && (GunClientState.combatRollSuppressed(player.getId())
				|| SoulAnchorSkillClientState.chainSlideLocksDodge(player.getId()))) {
			cir.setReturnValue(false);
			return;
		}
		if (!holdingGun
				&& com.tk.gun.item.MechanicianUndersuitItem
						.canUseArmorDodge(player)
				&& GunClientState.armorDodgeLocked(player.getId())) {
			cir.setReturnValue(false);
		}
	}
}
