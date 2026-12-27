package com.tk.gun.client.rig;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure GeckoLib pose cache for {@link PlayerLocomotionRig} (ordinary locomotion,
 * jump backpack poses, non-weapon upper-body skill overlays, and fixed preview).
 */
public final class PlayerLocomotionPoseBridge {
	private static final Set<String> CHANNELS_BASE = Set.of(
			"body.rotation", "body.position",
			"chest.rotation", "chest.position",
			"head.position",
			"arm_left.rotation", "arm_left.position",
			"arm_right.rotation", "arm_right.position",
			"leg_left.rotation", "leg_left.position",
			"leg_right.rotation", "leg_right.position");
	private static final Set<String> CHANNELS_WITH_HEAD_ROT = Set.of(
			"body.rotation", "body.position",
			"chest.rotation", "chest.position",
			"head.rotation", "head.position",
			"arm_left.rotation", "arm_left.position",
			"arm_right.rotation", "arm_right.position",
			"leg_left.rotation", "leg_left.position",
			"leg_right.rotation", "leg_right.position");
	private static final Set<String> CHANNELS_SKILL_UPPER = Set.of(
			"chest.rotation", "chest.position",
			"head.position",
			"arm_left.rotation", "arm_left.position",
			"arm_right.rotation", "arm_right.position");
	private static final Map<UUID, PoseSnapshot> POSES = new HashMap<>();

	private PlayerLocomotionPoseBridge() {
	}

	public static void register() {
		// No PlayerAnimator registration needed; applied directly via PlayerModelPoseMixin.
	}

	public static void capture(int playerId,
			Map<String, BowgunPlayerAnimatorPose.BonePose> bones,
			float tickDelta, boolean baseActive, boolean jumpBackpackActive,
			boolean fixedIdlePreview, boolean skillUpperActive,
			boolean landingOverlayActive) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return;
		}
		AbstractClientPlayerEntity player = client.world.getPlayers().stream()
				.filter(candidate -> candidate.getId() == playerId)
				.findFirst().orElse(null);
		if (player == null) {
			return;
		}
		boolean useSmoother = baseActive && !jumpBackpackActive
				&& !fixedIdlePreview && !skillUpperActive;
		Map<String, BowgunPlayerAnimatorPose.BonePose> evaluated = useSmoother
				? PlayerLocomotionSmoother.smooth(
						player, bones, tickDelta, landingOverlayActive)
				: bones;
		POSES.put(player.getUuid(), new PoseSnapshot(
				Map.copyOf(evaluated), client.world.getTime(),
				baseActive, jumpBackpackActive, fixedIdlePreview,
				skillUpperActive));
	}

	public static boolean hasFreshPose(UUID uuid) {
		MinecraftClient client = MinecraftClient.getInstance();
		PoseSnapshot snapshot = POSES.get(uuid);
		return client.world != null && snapshot != null
				&& client.world.getTime() - snapshot.gameTime() <= 2L;
	}

	public static boolean hasFreshPose(int playerId) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return false;
		}
		AbstractClientPlayerEntity player = client.world.getPlayers().stream()
				.filter(candidate -> candidate.getId() == playerId)
				.findFirst().orElse(null);
		return player != null && hasFreshPose(player.getUuid());
	}

	static boolean applyBasePose(AbstractClientPlayerEntity player,
			PlayerEntityModel<?> model) {
		PoseSnapshot snapshot = freshSnapshot(player);
		if (snapshot == null || !snapshot.baseActive()) {
			return false;
		}
		Set<String> channels = snapshot.jumpBackpackActive()
				? CHANNELS_WITH_HEAD_ROT : CHANNELS_BASE;
		Map<String, BowgunPlayerAnimatorPose.BonePose> bones = snapshot.bones();
		boolean yieldUpperBody = !snapshot.fixedIdlePreview()
				&& !snapshot.jumpBackpackActive()
				&& (player.handSwinging
						|| player.isUsingItem()
						|| isVanillaInteractiveArmPose(model.leftArmPose)
						|| isVanillaInteractiveArmPose(model.rightArmPose));
		if (!yieldUpperBody) {
			BowgunPlayerAnimatorPose.applyPathToPart(
					model.body, BowgunPlayerAnimatorPose.pathFor("torso"),
					bones, channels, true, true);
			BowgunPlayerAnimatorPose.applyPathToPart(
					model.head, BowgunPlayerAnimatorPose.pathFor("head"),
					bones, channels, true, snapshot.jumpBackpackActive());
			BowgunPlayerAnimatorPose.applyPathToPart(
					model.leftArm, BowgunPlayerAnimatorPose.pathFor("leftArm"),
					bones, channels, true, true);
			BowgunPlayerAnimatorPose.applyPathToPart(
					model.rightArm, BowgunPlayerAnimatorPose.pathFor("rightArm"),
					bones, channels, true, true);
		}
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.leftLeg, BowgunPlayerAnimatorPose.pathFor("leftLeg"),
				bones, channels, true, true);
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.rightLeg, BowgunPlayerAnimatorPose.pathFor("rightLeg"),
				bones, channels, true, true);
		return true;
	}

	private static boolean isVanillaInteractiveArmPose(
			BipedEntityModel.ArmPose pose) {
		return pose != null
				&& pose != BipedEntityModel.ArmPose.EMPTY
				&& pose != BipedEntityModel.ArmPose.ITEM;
	}

	static void applyLegsOnly(AbstractClientPlayerEntity player,
			PlayerEntityModel<?> model) {
		PoseSnapshot snapshot = freshSnapshot(player);
		if (snapshot == null || !snapshot.baseActive()) {
			return;
		}
		Map<String, BowgunPlayerAnimatorPose.BonePose> bones = snapshot.bones();
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.leftLeg, BowgunPlayerAnimatorPose.pathFor("leftLeg"),
				bones, CHANNELS_BASE, true, true);
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.rightLeg, BowgunPlayerAnimatorPose.pathFor("rightLeg"),
				bones, CHANNELS_BASE, true, true);
	}

	static boolean applySkillUpperOverlay(AbstractClientPlayerEntity player,
			PlayerEntityModel<?> model) {
		PoseSnapshot snapshot = freshSnapshot(player);
		if (snapshot == null || !snapshot.skillUpperActive()) {
			return false;
		}
		Map<String, BowgunPlayerAnimatorPose.BonePose> bones = snapshot.bones();
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.body, BowgunPlayerAnimatorPose.pathFor("torso"),
				bones, CHANNELS_SKILL_UPPER, true, true);
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.head, BowgunPlayerAnimatorPose.pathFor("head"),
				bones, CHANNELS_SKILL_UPPER, true, false);
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.leftArm, BowgunPlayerAnimatorPose.pathFor("leftArm"),
				bones, CHANNELS_SKILL_UPPER, true, true);
		BowgunPlayerAnimatorPose.applyPathToPart(
				model.rightArm, BowgunPlayerAnimatorPose.pathFor("rightArm"),
				bones, CHANNELS_SKILL_UPPER, true, true);
		return true;
	}

	private static PoseSnapshot freshSnapshot(AbstractClientPlayerEntity player) {
		if (player == null || player.getWorld() == null) {
			return null;
		}
		PoseSnapshot snapshot = POSES.get(player.getUuid());
		if (snapshot == null
				|| player.getWorld().getTime() - snapshot.gameTime() > 2L) {
			return null;
		}
		return snapshot;
	}

	public static void clear(UUID uuid) {
		if (uuid != null) {
			POSES.remove(uuid);
		}
	}

	public static void clear() {
		POSES.clear();
		PlayerLocomotionSmoother.clear();
	}

	private record PoseSnapshot(
			Map<String, BowgunPlayerAnimatorPose.BonePose> bones,
			long gameTime,
			boolean baseActive,
			boolean jumpBackpackActive,
			boolean fixedIdlePreview,
			boolean skillUpperActive) {
	}
}
