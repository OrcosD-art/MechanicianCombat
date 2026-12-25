package com.tk.gun.client.rig;

import com.tk.gun.TkGun;
import com.tk.gun.client.HunterSpearSkillClientState;
import com.tk.gun.client.JumpBackpackClientState;
import com.tk.gun.client.PlayerLocomotionAnimation;
import com.tk.gun.client.SoulAnchorSkillClientState;
import com.tk.gun.client.WarBannerSkillClientState;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.effect.StatusEffects;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Runs the hidden GeckoLib player rig (locomotion, backpack flight, non-weapon skills, preview). */
public final class PlayerLocomotionRigClient {
	private static EntityRendererFactory.Context context;
	private static final Map<UUID, RigBundle> RIGS = new HashMap<>();

	private record RigBundle(AbstractClientPlayerEntity player,
			PlayerLocomotionRig animatable,
			PlayerLocomotionRigRenderer renderer) {
	}

	public static void setContext(EntityRendererFactory.Context value) {
		context = value;
	}

	public static void renderIfActive(AbstractClientPlayerEntity player,
			float yaw, float tickDelta, MatrixStack matrices,
			VertexConsumerProvider consumers, int light) {
		if (!shouldEvaluate(player)) {
			if (player != null) {
				PlayerLocomotionPoseBridge.clear(player.getUuid());
				PlayerLocomotionSmoother.clearNormal(player.getUuid());
			}
			return;
		}
		RigBundle bundle = RIGS.get(player.getUuid());
		if (bundle == null || bundle.player() != player) {
			PlayerLocomotionRig animatable = new PlayerLocomotionRig(player);
			bundle = new RigBundle(player, animatable,
					new PlayerLocomotionRigRenderer(context, animatable));
			RIGS.put(player.getUuid(), bundle);
		}
		EntityRenderer<AbstractClientPlayerEntity> renderer = bundle.renderer();
		renderer.render(player, yaw, tickDelta, matrices, consumers, light);
	}

	public static boolean isJumpBackpackPoseActive(
			AbstractClientPlayerEntity player) {
		if (player == null || !player.isAlive() || TkGun.holdingGun(player)
				|| SoulAnchorSkillClientState.active(player.getId())) {
			return false;
		}
		JumpBackpackClientState.Phase phase =
				JumpBackpackClientState.phase(player.getId());
		return phase == JumpBackpackClientState.Phase.READY_TO_FLY
				|| phase == JumpBackpackClientState.Phase.FLYING
				|| phase == JumpBackpackClientState.Phase.FALLING
				|| phase == JumpBackpackClientState.Phase.HOVERING;
	}

	public static boolean isSkillUpperActive(
			AbstractClientPlayerEntity player) {
		if (player == null || !player.isAlive()) {
			return false;
		}
		int id = player.getId();
		return HunterSpearSkillClientState.isActive(id)
				|| (WarBannerSkillClientState.isActive(id)
						&& !WarBannerSkillClientState.usesGunAnimation(id));
	}

	public static boolean shouldEvaluateOrdinaryLocomotion(
			AbstractClientPlayerEntity player) {
		return context != null && player != null && player.isAlive()
				&& !player.isSpectator() && !player.isSneaking()
				&& !player.hasVehicle() && !player.isFallFlying()
				&& !player.isTouchingWater() && !player.isSwimming()
				&& !player.isInLava() && !player.isClimbing()
				&& !player.isUsingRiptide() && !player.isSleeping()
				&& !player.getAbilities().flying
				&& !player.hasStatusEffect(StatusEffects.LEVITATION)
				&& !TkGun.holdingGun(player)
				&& !SoulAnchorSkillClientState.active(player.getId())
				&& !isJumpBackpackPoseActive(player);
	}

	public static boolean shouldEvaluate(AbstractClientPlayerEntity player) {
		if (context == null || player == null || !player.isAlive()) {
			return false;
		}
		return PlayerLocomotionAnimation.isFixedIdlePreview(player.getId())
				|| isSkillUpperActive(player)
				|| isJumpBackpackPoseActive(player)
				|| shouldEvaluateOrdinaryLocomotion(player);
	}

	public static boolean hasActivePose(
			AbstractClientPlayerEntity player) {
		return player != null && !TkGun.holdingGun(player)
				&& !SoulAnchorSkillClientState.active(player.getId())
				&& PlayerLocomotionPoseBridge.hasFreshPose(player.getId());
	}

	public static void clear() {
		RIGS.clear();
	}

	private PlayerLocomotionRigClient() {
	}
}
