package com.tk.gun.mixin;

import com.tk.gun.TkGun;
import com.tk.gun.client.GunClientState;
import com.tk.gun.client.MeleeMovementSlowdown;
import com.tk.gun.client.SoulAnchorSkillClientState;
import com.tk.gun.client.TkGunClient;
import com.tk.gun.client.WarBannerSkillClientState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 专注期间清零移动输入；翻滚按下帧保留方向供 Combat Roll 计算翻滚向量。 */
@Mixin(KeyboardInput.class)
public abstract class FocusMovementLockMixin {
	@Inject(method = "method_3129(ZF)V", at = @At("TAIL"))
	private void mechaniciancombat$lockFocusMovement(boolean slowDown, float slowDownFactor, CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null) {
			return;
		}
		int playerId = client.player.getId();
		if (com.tk.gun.client.ArmorDressingClientState.locksInput(playerId)) {
			TkGunClient.cancelHeavySprintInertia();
			KeyboardInput locked = (KeyboardInput) (Object) this;
			locked.movementForward = 0.0F;
			locked.movementSideways = 0.0F;
			locked.jumping = false;
			locked.sneaking = false;
			return;
		}
		boolean holdingGun = TkGun.holdingGun(client.player);
		boolean warBannerLock =
				WarBannerSkillClientState.usesGunAnimation(playerId);
		SoulAnchorSkillClientState.Entry soulAnchor =
				SoulAnchorSkillClientState.get(playerId);
		boolean soulAnchorGunLock =
				SoulAnchorSkillClientState.gunAnchorLocksMovement(playerId);
		boolean soulAnchorDragLock =
				SoulAnchorSkillClientState.dragging(playerId);
		if (!holdingGun && !warBannerLock && !soulAnchorGunLock
				&& !soulAnchorDragLock) {
			TkGunClient.cancelHeavySprintInertia();
			return;
		}
		boolean focusLock = GunClientState.focusMovementLocked(playerId);
		GunClientState.Entry entry = GunClientState.get(playerId);
		boolean dashMeleeHold = entry != null && entry.active()
				&& entry.dashMeleeActive;
		boolean atk3Lock = entry != null && entry.state == TkGun.State.MELEE
				&& TkGun.isMeleeExReadyStep(entry.shotIndex)
				&& !entry.meleeReturning
				&& !entry.meleeHoldOver;
		boolean kineticSwordLock = entry != null
				&& entry.state == TkGun.State.MELEE
				&& !entry.meleeReturning
				&& TkGun.isMeleeWeapon(client.player);
		boolean holdOverLock = entry != null && entry.state == TkGun.State.MELEE
				&& entry.meleeHoldOver && !entry.meleeReturning;
		boolean veritasMeleeLock = entry != null
				&& entry.state == TkGun.State.MELEE
				&& !entry.meleeReturning;
		boolean veritasSpLock = entry != null && entry.state == TkGun.State.MELEE
				&& ((!entry.meleeReturning && TkGun.isVeritasSpStep(entry.shotIndex))
						|| (entry.meleeReturning
								&& entry.shotIndex == TkGun.MELEE_SP_TO_IDLE_SHOT_INDEX));
		boolean skillJumpLock = entry != null
				&& entry.state == TkGun.State.SKILL_JUMP
				&& !TkGun.isBasicCombatWeapon(client.player);
		boolean basicCombatAirControl = entry != null
				&& (entry.state == TkGun.State.SKILL_JUMP
						|| entry.state == TkGun.State.FALL_ATTACK)
				&& TkGun.isBasicCombatWeapon(client.player);
		boolean fallAttackLock = entry != null
				&& ((entry.state == TkGun.State.FALL_ATTACK
						&& !TkGun.isBasicCombatWeapon(client.player))
						|| entry.state == TkGun.State.FALL_ATTACK_RECOVERY);
		boolean mortarLock = entry != null && entry.state.isMortar();
		boolean slideLock = GunClientState.slideMovementLocked(playerId);
		boolean movementLock = focusLock || warBannerLock || soulAnchorGunLock
				|| soulAnchorDragLock || dashMeleeHold || atk3Lock
				|| kineticSwordLock || veritasMeleeLock
				|| holdOverLock || veritasSpLock || skillJumpLock
				|| fallAttackLock || mortarLock || slideLock;
		KeyboardInput self = (KeyboardInput) (Object) this;
		if (!movementLock) {
			if (basicCombatAirControl) {
				// Regular unboosted melee jumps restore full 100% directional
				// air movement; boosted sprint leaps retain 30% micro-steering.
				if (entry.kineticSwordRunJump) {
					self.movementForward *= TkGun.BASIC_COMBAT_JUMP_AIR_CONTROL;
					self.movementSideways *= TkGun.BASIC_COMBAT_JUMP_AIR_CONTROL;
				}
				self.jumping = false;
				self.sneaking = false;
				TkGunClient.cancelHeavySprintInertia();
				return;
			}
			float meleeMultiplier =
					MeleeMovementSlowdown.inputMultiplier(playerId);
			self.movementForward *= meleeMultiplier;
			self.movementSideways *= meleeMultiplier;
			if (TkGunClient.shouldApplyGunWalkSlowdown(client)) {
				self.movementForward *= TkGunClient.GUN_WALK_SPEED_MULTIPLIER;
				self.movementSideways *= TkGunClient.GUN_WALK_SPEED_MULTIPLIER;
			}
			TkGunClient.tickHeavySprintInertiaPreTravel(client, self);
			return;
		}
		TkGunClient.cancelHeavySprintInertia();
		boolean rollTrigger = TkGunClient.isRollTriggerTick(client);
		if (movementLock && !rollTrigger) {
			self.movementForward = 0.0F;
			self.movementSideways = 0.0F;
			if (client.player.isSprinting()) {
				client.player.setSprinting(false);
			}
			// Brake residual horizontal inertia (e.g. sprint momentum or ice) during
			// stationary focus/mortar stances, while preserving AIM_SLIDE forward glide.
			boolean allowSlideGlide = entry != null
					&& entry.state == TkGun.State.AIM_SLIDE;
			if ((focusLock || mortarLock || atk3Lock) && !allowSlideGlide
					&& client.player.isOnGround()) {
				var velocity = client.player.getVelocity();
				double horizSq = velocity.x * velocity.x + velocity.z * velocity.z;
				if (horizSq > 1.0E-6D && horizSq <= 0.16D) {
					double factor = horizSq < 0.0009D ? 0.0D : 0.25D;
					client.player.setVelocity(
							velocity.x * factor, velocity.y, velocity.z * factor);
				}
			}
		}
		self.jumping = false;
		if (!soulAnchorDragLock) {
			self.sneaking = false;
		}
	}
}
