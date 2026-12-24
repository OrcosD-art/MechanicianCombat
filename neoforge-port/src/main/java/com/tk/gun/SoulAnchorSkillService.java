package com.tk.gun;

import com.tk.gun.entity.SoulAnchorEntity;
import com.tk.gun.item.ArmorPartItem;
import com.tk.gun.item.ArmorUpgradeData;
import com.tk.gun.net.SoulAnchorSkillPayload;
import com.tk.gun.net.SoulAnchorStatusPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Chestplate T1 Soul Anchor skill, independent of the gun state machine. */
public final class SoulAnchorSkillService {
	/** First-person throw reaches its final authored keyframe at 0.25s. */
	private static final int THROW_TICKS = 5;
	private static final int GUN_THROW_TICKS = 5;
	private static final int PLAYER_DRAG_TIMEOUT_TICKS = 40;
	private static final int ENTITY_DRAG_TICKS = 10;
	private static final int ANCHOR_FLIGHT_TIMEOUT_TICKS = 100;
	/** Hit lead-in + soul_anchor_3.gif -> static chain before any drag. */
	private static final int ANCHOR_TRANSITION_TICKS = 6;
	private static final int CHAIN_SLIDING_TICKS = 14;
	private static final int CHAIN_SLIDING_TO_IDLE_TICKS = 5;
	private static final int CHAIN_SLIDING_TO_RUN_TICKS = 5;
	/** Covers throw + maximum flight + impact stall + either recovery path. */
	private static final int ACCELERATION_PAUSE_HOLD_TICKS = 200;
	private static final double CHAIN_SLIDING_DISTANCE = 12.0D;
	private static final double CHAIN_SLIDING_ARRIVAL_DISTANCE = 0.5D;
	private static final int CLIENT_HOLD_TIMEOUT_TICKS = 1200;
	private static final int READY_INITIAL_TIMEOUT_TICKS = 60;
	private static final int READY_KEEPALIVE_TIMEOUT_TICKS = 40;
	private static final int READY_RESYNC_INTERVAL_TICKS = 600;
	private static final double TARGET_RANGE = 32.0D;
	private static final double MAX_ANCHOR_FLIGHT_DISTANCE = 36.0D;
	private static final double MAX_CAMERA_OFFSET_SQ = 16.0D * 16.0D;
	private static final double FIREWORK_FORWARD_SPEED = 1.5D;
	private static final double FIREWORK_FORWARD_BIAS = 0.1D;
	private static final double FIREWORK_VELOCITY_BLEND = 0.5D;

	private enum Stage {
		READY,
		THROW,
		ANCHOR_FLYING,
		PLAYER_DRAG,
		ENTITY_DRAG,
		GUN_THROWING,
		GUN_FLYING,
		GUN_ENTITY_DRAG,
		GUN_SLIDING,
		GUN_SLIDING_TO_IDLE,
		GUN_SLIDING_TO_RUN,
		GUN_RECALL
	}

	private static final class Skill {
		Stage stage = Stage.THROW;
		boolean gun;
		boolean sword;
		boolean readyFromRun;
		long stageStart;
		long stageEnd;
		long lastReadySyncAt;
		int anchorId = -1;
		long anchorLandedAt;
		boolean hookedWasMarked;
		int lastPhase = -1;
		boolean throwSoundPlayed;
		int targetId = -1;
		boolean targetHighlighted;
		double slideDirX;
		double slideDirZ;
		boolean returnToRunAfterSlide;
		boolean slideDashPaused;
		long slidePausedDashTicks;
		long slidePausedSpeedBoostTicks;
		double slideResumeSpeed;
		boolean hasCamera;
		double cameraX;
		double cameraY;
		double cameraZ;
		float cameraYaw;
		float cameraPitch;
		Vec3d releaseAimPoint;
		Vec3d releaseAimDirection;
		final List<Integer> vortexPulledEntityIds = new ArrayList<>();
	}

	private record AimRay(Vec3d origin, Vec3d direction) {
	}

	private static final Map<UUID, Skill> SKILLS = new HashMap<>();

	private SoulAnchorSkillService() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server ->
				server.getPlayerManager().getPlayerList()
						.forEach(SoulAnchorSkillService::tick));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				finish(handler.player));
		ServerLifecycleEvents.SERVER_STOPPED.register(server ->
				SKILLS.clear());
	}

	public static boolean isAvailable(ServerPlayerEntity player) {
		if (player == null || !player.isAlive() || player.isSpectator()
				|| !player.isOnGround() && TkGun.holdingGun(player)
						&& !TkGun.isBasicCombatWeapon(player)) {
			return false;
		}
		return hasInstalledModules(player);
	}

	private static boolean hasInstalledModules(
			net.minecraft.entity.player.PlayerEntity player) {
		return ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C3)
				&& ArmorUpgradeData.hasSuitPart(
						player, ArmorPartItem.Kind.T1);
	}

	public static boolean press(ServerPlayerEntity player,
			com.tk.gun.net.SoulAnchorInputPayload payload) {
		boolean sprintingAtPress = payload != null && payload.sprinting();
		if (!isAvailable(player) || player.isUsingItem()) {
			return false;
		}
		TkGunServer.PState current = TkGunServer.state(player);
		if (player.getWorld().getTime() < current.battleBannerCastUntil) {
			return false;
		}
		boolean gun = TkGun.holdingGun(player);
		if (gun) {
			if (current.state != TkGun.State.IDLE || current.deployed) {
				return false;
			}
		}
		return startReady(player, gun, TkGun.isBasicCombatWeapon(player),
				sprintingAtPress, payload);
	}

	public static void updateAimCamera(ServerPlayerEntity player,
			com.tk.gun.net.SoulAnchorInputPayload payload) {
		if (player == null || payload == null) {
			return;
		}
		Skill skill = SKILLS.get(player.getUuid());
		if (skill == null || skill.stage != Stage.READY) {
			return;
		}
		long now = player.getWorld().getTime();
		skill.stageEnd = now + READY_KEEPALIVE_TIMEOUT_TICKS;
		if (now - skill.lastReadySyncAt >= READY_RESYNC_INTERVAL_TICKS) {
			skill.lastReadySyncAt = now;
			syncPhase(player, skill, SoulAnchorSkillPayload.READY,
					CLIENT_HOLD_TIMEOUT_TICKS);
		}
		applyCamera(skill, payload);
		selectTarget(player, skill);
	}

	public static void release(ServerPlayerEntity player,
			com.tk.gun.net.SoulAnchorInputPayload payload) {
		if (player == null) {
			return;
		}
		Skill skill = SKILLS.get(player.getUuid());
		if (skill == null || skill.stage != Stage.READY) {
			return;
		}
		applyCamera(skill, payload);
		pauseAccelerationCountdown(player, skill);
		selectTarget(player, skill);
		AimRay ray = resolveAimRay(player, skill);
		skill.releaseAimDirection = ray.direction();
		skill.releaseAimPoint = computeCrosshairAimPoint(player, ray);
		clearReadyTarget(player, skill);
		beginStage(player, skill,
				usesGunMotion(skill) ? Stage.GUN_THROWING : Stage.THROW,
				usesGunMotion(skill) ? GUN_THROW_TICKS : THROW_TICKS);
	}

	public static void cancel(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		Skill skill = SKILLS.get(player.getUuid());
		if (skill != null && canSneakRecall(skill.stage)) {
			cancelDrag(player, skill);
		}
	}

	public static void finishForPlayer(ServerPlayerEntity player) {
		if (player != null) {
			finish(player);
		}
	}

	public static boolean isActive(ServerPlayerEntity player) {
		return player != null && SKILLS.containsKey(player.getUuid());
	}

	/** Melee may begin during anchor recall, where it owns the visible pose. */
	public static boolean allowsMeleeStart(ServerPlayerEntity player) {
		Skill skill = player == null ? null : SKILLS.get(player.getUuid());
		return skill == null || skill.stage == Stage.GUN_RECALL;
	}

	private static boolean startReady(ServerPlayerEntity player, boolean gun,
									  boolean sword, boolean sprintingAtPress,
									  com.tk.gun.net.SoulAnchorInputPayload payload) {
		if (SKILLS.containsKey(player.getUuid())) {
			return false;
		}
		Skill skill = new Skill();
		applyCamera(skill, payload);
		skill.gun = gun;
		skill.sword = sword;
		skill.readyFromRun = sword
				&& (sprintingAtPress || player.isSprinting());
		skill.stage = Stage.READY;
		skill.stageStart = player.getWorld().getTime();
		skill.stageEnd = skill.stageStart + READY_INITIAL_TIMEOUT_TICKS;
		skill.lastReadySyncAt = skill.stageStart;
		TkGunServer.PState gunState = TkGunServer.state(player);
		skill.returnToRunAfterSlide = usesGunMotion(skill)
				&& (sprintingAtPress || player.isSprinting()
				|| skill.stageStart < gunState.dashUntil
				|| skill.stageStart < gunState.speedBoostUntil);
		if (skill.returnToRunAfterSlide) {
			skill.slideResumeSpeed = Math.max(0.28D, Math.min(0.42D,
					player.getVelocity().horizontalLength()));
		}
		SKILLS.put(player.getUuid(), skill);
		suppressReadySprint(player);
		syncPhase(player, skill, SoulAnchorSkillPayload.READY,
				CLIENT_HOLD_TIMEOUT_TICKS);
		selectTarget(player, skill);
		return true;
	}

	private static void tick(ServerPlayerEntity player) {
		Skill skill = SKILLS.get(player.getUuid());
		if (skill == null) {
			return;
		}
		if (!player.isAlive() || !isArmorStillInstalled(player)) {
			finish(player);
			return;
		}
		long now = player.getWorld().getTime();
		if (skill.stage == Stage.READY) {
			if (now >= skill.stageEnd) {
				finish(player);
				return;
			}
			suppressReadySprint(player);
			selectTarget(player, skill);
			return;
		}
		if (!usesGunMotion(skill)) {
			player.setSprinting(false);
		}
		if (!skill.throwSoundPlayed && now >= skill.stageStart + 3L
				&& (skill.stage == Stage.THROW
						|| skill.stage == Stage.GUN_THROWING)) {
			skill.throwSoundPlayed = true;
			TkGunServer.playSound(player, TkGun.SND_CHAIN, 1.0F, 1.0F);
		}
		if (skill.gun && locksGunMovement(skill.stage)) {
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
		}
		switch (skill.stage) {
			case READY -> {
			}
			case THROW -> {
				if (now >= skill.stageEnd) {
					if (!spawnAnchor(player, skill)) {
						finish(player);
					}
				}
			}
			case GUN_THROWING -> {
				if (now >= skill.stageEnd && !spawnAnchor(player, skill)) {
					finish(player);
				}
			}
			case ANCHOR_FLYING, GUN_FLYING -> observeAnchor(player, skill, now);
			case PLAYER_DRAG -> pullPlayerToAnchor(player, skill, now);
			case GUN_SLIDING -> slidePlayerToAnchor(player, skill, now);
			case ENTITY_DRAG, GUN_ENTITY_DRAG, GUN_RECALL ->
					observeRecall(player, skill, now);
			case GUN_SLIDING_TO_IDLE ->
					tickSlidingToIdle(player, skill, now);
			case GUN_SLIDING_TO_RUN ->
					tickSlidingToRun(player, skill, now);
		}
	}

	private static boolean locksGunMovement(Stage stage) {
		return stage == Stage.GUN_SLIDING_TO_IDLE;
	}

	private static void suppressReadySprint(ServerPlayerEntity player) {
		TkGunServer.PState state = TkGunServer.state(player);
		if (TkGun.holdingGun(player)
				&& player.getWorld().getTime() < state.dashUntil) {
			return;
		}
		player.setSprinting(false);
	}

	private static boolean spawnAnchor(ServerPlayerEntity player, Skill skill) {
		Vec3d fallbackDirection = skill.releaseAimDirection != null
				&& skill.releaseAimDirection.lengthSquared() > 1.0E-6D
				? skill.releaseAimDirection.normalize()
				: resolveAimRay(player, skill).direction();
		double yaw = Math.toRadians(player.getYaw());
		Vec3d left = new Vec3d(Math.cos(yaw), 0.0D, Math.sin(yaw));
		Vec3d rawSpawn = player.getPos()
				.add(0.0D, player.getStandingEyeHeight() * 0.72D, 0.0D)
				.add(left.multiply(0.32D))
				.add(fallbackDirection.multiply(0.45D));
		Vec3d eye = player.getEyePos();
		BlockHitResult spawnClip = player.getServerWorld().raycast(
				new RaycastContext(eye, rawSpawn,
						RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE, player));
		Vec3d spawn = spawnClip.getType() == HitResult.Type.MISS
				? rawSpawn
				: eye.add(rawSpawn.subtract(eye).normalize().multiply(
						Math.max(0.0D, eye.distanceTo(spawnClip.getPos()) - 0.12D)));

		Vec3d direction = fallbackDirection;
		Entity marked = skill.targetId < 0 ? null
				: player.getServerWorld().getEntityById(skill.targetId);
		if (marked instanceof LivingEntity living && living.isAlive()) {
			Vec3d toTarget = living.getBoundingBox().getCenter().subtract(spawn);
			if (toTarget.lengthSquared() > 1.0E-6D) {
				direction = toTarget.normalize();
			}
		} else {
			skill.targetId = -1;
			if (skill.releaseAimPoint != null) {
				Vec3d toAim = skill.releaseAimPoint.subtract(spawn);
				if (toAim.lengthSquared() > 0.25D
						&& toAim.dotProduct(fallbackDirection) > 0.5D) {
					direction = toAim.normalize();
				}
			}
		}
		SoulAnchorEntity anchor = new SoulAnchorEntity(
				TkGunServer.SOUL_ANCHOR_ENTITY, player.getWorld(), player);
		anchor.setNoGravity(true);
		anchor.setPosition(spawn.x, spawn.y, spawn.z);
		anchor.setVelocity(direction.multiply(2.75D));
		player.getServerWorld().spawnEntity(anchor);
		skill.anchorId = anchor.getId();
		skill.anchorLandedAt = 0L;
		skill.hookedWasMarked = false;
		skill.stage = usesGunMotion(skill)
				? Stage.GUN_FLYING : Stage.ANCHOR_FLYING;
		skill.stageStart = player.getWorld().getTime();
		skill.stageEnd = skill.stageStart + ANCHOR_FLIGHT_TIMEOUT_TICKS;
		// The authored throw clip is a hold-on-last-frame animation.  Keep its
		// final pose active for the anchor's whole flight instead of letting the
		// original 0.5s client phase expire at the exact spawn frame.
		syncPhase(player, skill, SoulAnchorSkillPayload.ANCHOR_FLIGHT,
				CLIENT_HOLD_TIMEOUT_TICKS);
		return true;
	}

	private static void observeAnchor(ServerPlayerEntity player, Skill skill,
			long now) {
		Entity entity = player.getServerWorld().getEntityById(skill.anchorId);
		if (!(entity instanceof SoulAnchorEntity anchor)
				|| anchor.isRemoved()) {
			finish(player);
			return;
		}
		if (anchor.anchorState() == SoulAnchorEntity.State.FLYING
				&& skill.targetId >= 0) {
			Entity marked = player.getServerWorld()
					.getEntityById(skill.targetId);
			if (marked instanceof LivingEntity living && living.isAlive()) {
				Vec3d steer = living.getBoundingBox().getCenter()
						.subtract(anchor.getPos());
				if (steer.lengthSquared() > 1.0E-6D) {
					anchor.setVelocity(steer.normalize().multiply(2.75D));
					anchor.velocityModified = true;
				}
			} else {
				skill.targetId = -1;
			}
		}
		if (anchor.anchorState() != SoulAnchorEntity.State.ANCHORED) {
			boolean exceededRange = anchor.anchorState() == SoulAnchorEntity.State.FLYING
					&& anchor.squaredDistanceTo(player)
							>= MAX_ANCHOR_FLIGHT_DISTANCE * MAX_ANCHOR_FLIGHT_DISTANCE;
			if (now >= skill.stageEnd || exceededRange) {
				anchor.retrieve(player);
				resumeAccelerationCountdown(player, skill, now);
				beginStage(player, skill, Stage.GUN_RECALL,
						recallTicks(skill));
			}
			return;
		}
		if (skill.anchorLandedAt == 0L) {
			skill.anchorLandedAt = now;
			Entity landedHooked = anchor.hookedEntity();
			if (landedHooked instanceof LivingEntity living && living.isAlive()) {
				skill.hookedWasMarked = SoulAnchorMarks.isMarked(living);
				SoulAnchorMarks.mark(living, player);
				SoulChainAbility.markPullActive(living, now);
			} else {
				skill.hookedWasMarked = false;
			}
			// Entity hooks never enter the gun-slide branch. Continue the
			// acceleration clock immediately instead of staying paused.
			if (usesGunMotion(skill) && anchor.hookedEntityId() >= 0) {
				resumeAccelerationCountdown(player, skill, now);
			}
			syncPhase(player, skill,
					SoulAnchorSkillPayload.ANCHOR_STALL,
					ANCHOR_TRANSITION_TICKS);
		}
		// Keep the landed anchor fixed while the client plays the impact
		// transition; the player remains free to move.
		if (now < skill.anchorLandedAt + ANCHOR_TRANSITION_TICKS) {
			return;
		}
		Entity hooked = anchor.hookedEntity();
		int hookedId = anchor.hookedEntityId();
		if (hookedId >= 0
				&& (hooked == null || !hooked.isAlive())) {
			anchor.retrieve(player);
			resumeAccelerationCountdown(player, skill, now);
			beginStage(player, skill, Stage.GUN_RECALL,
					recallTicks(skill));
		} else if (hooked != null && hooked.isAlive()) {
			boolean wasMarked = skill.hookedWasMarked;
			if (hooked instanceof LivingEntity living) {
				SoulAnchorMarks.mark(living, player);
				SoulChainAbility.markPullActive(living, now);
			}
			skill.vortexPulledEntityIds.clear();
			if (wasMarked && hooked instanceof LivingEntity living
					&& ArmorUpgradeData.hasBinderSoulVortex(player)) {
				// Re-hooking a marked target refreshes cooldown, triggers max
				// Soul Chain links, and pulls all chained entities simultaneously.
				player.getItemCooldownManager().remove(
						TkGunServer.SOUL_ANCHOR_PART);
				List<LivingEntity> chained =
						SoulChainAbility.triggerVortexMaxChain(player, living);
				for (LivingEntity linked : chained) {
					if (linked != null && linked.isAlive()) {
						SoulChainAbility.markPullActive(linked, now);
						if (linked.getId() != hookedId) {
							skill.vortexPulledEntityIds.add(linked.getId());
						}
					}
				}
			}
			anchor.retrieve(player);
			beginStage(player, skill,
					usesGunMotion(skill)
							? Stage.GUN_ENTITY_DRAG : Stage.ENTITY_DRAG,
					ENTITY_DRAG_TICKS);
		} else if (ArmorUpgradeData.hasBinderSoulHook(player)) {
			if (usesGunMotion(skill)) {
				beginGunSliding(player, skill, anchor);
			} else {
				beginStage(player, skill, Stage.PLAYER_DRAG,
						PLAYER_DRAG_TIMEOUT_TICKS);
			}
		} else {
			// Soul Anchor without Soul Hook automatically recalls on block hit.
			anchor.retrieve(player);
			resumeAccelerationCountdown(player, skill, now);
			beginStage(player, skill, Stage.GUN_RECALL,
					recallTicks(skill));
		}
	}

	private static void pullPlayerToAnchor(ServerPlayerEntity player,
			Skill skill, long now) {
		Entity entity = player.getServerWorld().getEntityById(skill.anchorId);
		if (!(entity instanceof SoulAnchorEntity anchor)
				|| anchor.isRemoved()) {
			finish(player);
			return;
		}
		Vec3d target = anchor.getPos().add(0.0D, 0.8D, 0.0D);
		Vec3d delta = target.subtract(player.getPos());
		if (delta.lengthSquared() < 2.25D || now >= skill.stageEnd) {
			anchor.discard();
			finish(player);
			return;
		}
		Vec3d direction = delta.normalize();
		Vec3d current = player.getVelocity();
		// Vanilla FireworkRocketEntity's elytra acceleration:
		// current + direction*0.1 + (direction*1.5 - current)*0.5.
		Vec3d accelerated = current.add(
				direction.x * FIREWORK_FORWARD_BIAS
						+ (direction.x * FIREWORK_FORWARD_SPEED - current.x)
								* FIREWORK_VELOCITY_BLEND,
				direction.y * FIREWORK_FORWARD_BIAS
						+ (direction.y * FIREWORK_FORWARD_SPEED - current.y)
								* FIREWORK_VELOCITY_BLEND,
				direction.z * FIREWORK_FORWARD_BIAS
						+ (direction.z * FIREWORK_FORWARD_SPEED - current.z)
								* FIREWORK_VELOCITY_BLEND);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.setSprinting(false);
		player.setVelocity(accelerated);
		player.velocityModified = true;
	}

	private static void beginGunSliding(ServerPlayerEntity player, Skill skill,
			SoulAnchorEntity anchor) {
		Vec3d delta = anchor.getPos().subtract(player.getPos());
		Vec3d direction = new Vec3d(delta.x, 0.0D, delta.z);
		if (direction.lengthSquared() < 1.0E-6D) {
			Vec3d look = player.getRotationVector();
			direction = new Vec3d(look.x, 0.0D, look.z);
		}
		if (direction.lengthSquared() < 1.0E-6D) {
			direction = Vec3d.fromPolar(0.0F, player.getYaw());
		}
		direction = direction.normalize();
		skill.slideDirX = direction.x;
		skill.slideDirZ = direction.z;
		float yaw = (float) Math.toDegrees(
				Math.atan2(-direction.x, direction.z));
		player.setYaw(yaw);
		player.setHeadYaw(yaw);
		player.setBodyYaw(yaw);
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		pauseAccelerationCountdown(player, skill);
		beginStage(player, skill, Stage.GUN_SLIDING,
				CHAIN_SLIDING_TICKS + 1);
	}

	private static void slidePlayerToAnchor(ServerPlayerEntity player,
			Skill skill, long now) {
		Entity entity = player.getServerWorld().getEntityById(skill.anchorId);
		if (!(entity instanceof SoulAnchorEntity anchor)
				|| anchor.isRemoved()) {
			finish(player);
			return;
		}
		Vec3d toAnchor = anchor.getPos().subtract(player.getPos());
		double remaining = Math.hypot(toAnchor.x, toAnchor.z);
		if (remaining <= CHAIN_SLIDING_ARRIVAL_DISTANCE) {
			TkGun.LOGGER.info("[mechaniciancombat] gun anchor slide stopped at anchor: "
							+ "remaining={} stageTicksLeft={} player={}",
					Math.round(remaining * 1000.0D) / 1000.0D,
					Math.max(0L, skill.stageEnd - now),
					player.getName().getString());
			completeGunSliding(player, skill, anchor, now);
			return;
		}
		if (now >= skill.stageEnd) {
			completeGunSliding(player, skill, anchor, now);
			return;
		}
		int step = (int) Math.max(1L,
				Math.min(CHAIN_SLIDING_TICKS, now - skill.stageStart));
		double before = slideProgress((step - 1)
				/ (double) CHAIN_SLIDING_TICKS);
		double after = slideProgress(step
				/ (double) CHAIN_SLIDING_TICKS);
		double speed = Math.min(remaining,
				CHAIN_SLIDING_DISTANCE * (after - before));
		Vec3d velocity = player.getVelocity();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		player.setVelocity(skill.slideDirX * speed, velocity.y,
				skill.slideDirZ * speed);
		player.velocityModified = true;
	}

	private static void completeGunSliding(ServerPlayerEntity player,
			Skill skill, SoulAnchorEntity anchor, long now) {
		Vec3d velocity = player.getVelocity();
		player.setVelocity(0.0D, velocity.y, 0.0D);
		player.velocityModified = true;
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		anchor.retrieve(player);
		resumeAccelerationCountdown(player, skill, now);
		if (skill.returnToRunAfterSlide) {
			if (TkGun.holdingGun(player)) {
				player.setSprinting(true);
			}
			beginStage(player, skill, Stage.GUN_SLIDING_TO_RUN,
					CHAIN_SLIDING_TO_RUN_TICKS);
		} else {
			beginStage(player, skill, Stage.GUN_SLIDING_TO_IDLE,
					CHAIN_SLIDING_TO_IDLE_TICKS);
		}
	}

	private static double slideProgress(double progress) {
		double clamped = Math.max(0.0D, Math.min(1.0D, progress));
		return clamped * (2.0D - clamped);
	}

	/**
	 * The returning anchor may disappear before the authored transition ends.
	 * Keep the transition phase alive for its full duration so the rig can
	 * finish chain_sliding_to_idle instead of snapping directly to idle.
	 */
	private static void tickSlidingToIdle(ServerPlayerEntity player,
			Skill skill, long now) {
		if (now < skill.stageEnd) {
			return;
		}
		Entity entity = player.getServerWorld().getEntityById(skill.anchorId);
		if (entity instanceof SoulAnchorEntity anchor && !anchor.isRemoved()) {
			anchor.discard();
		}
		finish(player);
	}

	/** Finish the authored run-facing transition before returning input control. */
	private static void tickSlidingToRun(ServerPlayerEntity player,
			Skill skill, long now) {
		applySlidingToRunMovement(player, skill, now);
		if (now < skill.stageEnd) {
			return;
		}
		Entity entity = player.getServerWorld().getEntityById(skill.anchorId);
		if (entity instanceof SoulAnchorEntity anchor && !anchor.isRemoved()) {
			anchor.discard();
		}
		finish(player);
	}

	/**
	 * Reintroduce movement input over the five-tick authored transition. The
	 * speed ramps from 20% to the pre-slide sprint speed so the player does not
	 * snap from the slide's zeroed velocity directly into full sprint.
	 */
	private static void applySlidingToRunMovement(ServerPlayerEntity player,
			Skill skill, long now) {
		if (TkGun.holdingGun(player)) {
			player.setSprinting(true);
		}
		Vec3d direction = new Vec3d(
				player.sidewaysSpeed, 0.0D, player.forwardSpeed)
				.rotateY(-(float) Math.toRadians(player.getYaw()));
		if (direction.lengthSquared() < 1.0E-4D) {
			direction = new Vec3d(
					skill.slideDirX, 0.0D, skill.slideDirZ);
		}
		if (direction.lengthSquared() < 1.0E-6D) {
			return;
		}
		direction = direction.normalize();
		long elapsed = Math.max(1L, Math.min(
				CHAIN_SLIDING_TO_RUN_TICKS,
				now - skill.stageStart + 1L));
		double progress = elapsed / (double) CHAIN_SLIDING_TO_RUN_TICKS;
		double eased = progress * progress * (3.0D - 2.0D * progress);
		double speed = Math.max(0.28D, skill.slideResumeSpeed)
				* (0.2D + 0.8D * eased);
		Vec3d velocity = player.getVelocity();
		player.setVelocity(direction.x * speed, velocity.y,
				direction.z * speed);
		player.velocityModified = true;
	}

	private static void pauseAccelerationCountdown(ServerPlayerEntity player,
			Skill skill) {
		if (!skill.returnToRunAfterSlide || skill.slideDashPaused) {
			return;
		}
		long now = player.getWorld().getTime();
		TkGunServer.PState state = TkGunServer.state(player);
		skill.slidePausedDashTicks = Math.max(0L, state.dashUntil - now);
		skill.slidePausedSpeedBoostTicks =
				Math.max(0L, state.speedBoostUntil - now);
		if (skill.slidePausedDashTicks > 0L) {
			state.dashUntil = now + ACCELERATION_PAUSE_HOLD_TICKS;
		}
		if (skill.slidePausedSpeedBoostTicks > 0L) {
			state.speedBoostUntil = now + ACCELERATION_PAUSE_HOLD_TICKS;
		}
		skill.slideDashPaused = true;
		TkGunServer.rebroadcast(player);
	}

	private static void resumeAccelerationCountdown(ServerPlayerEntity player,
			Skill skill, long now) {
		if (!skill.slideDashPaused) {
			return;
		}
		skill.slideDashPaused = false;
		TkGunServer.PState state = TkGunServer.state(player);
		state.dashUntil = now + skill.slidePausedDashTicks;
		state.speedBoostUntil =
				now + skill.slidePausedSpeedBoostTicks;
		TkGunServer.rebroadcast(player);
	}

	private static void observeRecall(ServerPlayerEntity player, Skill skill,
			long now) {
		pullVortexEntities(player, skill);
		Entity entity = player.getServerWorld().getEntityById(skill.anchorId);
		if (!(entity instanceof SoulAnchorEntity anchor)
				|| anchor.isRemoved() || now >= skill.stageEnd) {
			if (entity instanceof SoulAnchorEntity anchor2) {
				anchor2.discard();
			}
			finish(player);
		}
	}

	private static void pullVortexEntities(ServerPlayerEntity player,
			Skill skill) {
		if (skill.vortexPulledEntityIds.isEmpty()
				|| (skill.stage != Stage.ENTITY_DRAG
						&& skill.stage != Stage.GUN_ENTITY_DRAG)) {
			return;
		}
		ServerWorld world = player.getServerWorld();
		for (int entityId : skill.vortexPulledEntityIds) {
			Entity target = world.getEntityById(entityId);
			if (!(target instanceof LivingEntity living) || !living.isAlive()) {
				continue;
			}
			if (player.squaredDistanceTo(living) <= 6.25D) {
				continue;
			}
			SoulChainAbility.markPullActive(living, world.getTime());
			Vec3d center = living.getBoundingBox().getCenter();
			Vec3d pull = player.getPos().subtract(center).multiply(0.1D);
			living.setVelocity(living.getVelocity().add(pull));
			living.velocityModified = true;
			living.fallDistance = 0.0F;
		}
	}

	private static boolean isDragging(Stage stage) {
		return stage == Stage.PLAYER_DRAG
				|| stage == Stage.ENTITY_DRAG
				|| stage == Stage.GUN_ENTITY_DRAG;
	}

	private static boolean canSneakRecall(Stage stage) {
		return stage == Stage.ANCHOR_FLYING
				|| stage == Stage.GUN_FLYING
				|| isDragging(stage);
	}

	private static void cancelDrag(ServerPlayerEntity player, Skill skill) {
		clearReadyTarget(player, skill);
		Entity entity = player.getServerWorld().getEntityById(skill.anchorId);
		if (entity instanceof SoulAnchorEntity anchor) {
			anchor.cancelRetrieve(player);
		}
		Vec3d velocity = player.getVelocity();
		player.setVelocity(0.0D, velocity.y, 0.0D);
		player.velocityModified = true;
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		beginStage(player, skill, Stage.GUN_RECALL,
				recallTicks(skill));
	}

	private static void selectTarget(ServerPlayerEntity player, Skill skill) {
		LivingEntity target = findAimTarget(player, skill);
		if (target != null && target.getId() == skill.targetId) {
			return;
		}
		clearReadyTarget(player, skill);
		if (target == null) {
			skill.targetId = -1;
			return;
		}
		skill.targetId = target.getId();
		skill.targetHighlighted = true;
		broadcastStatus(player, skill.targetId,
				SoulAnchorStatusPayload.READY_TARGET,
				CLIENT_HOLD_TIMEOUT_TICKS, SoulAnchorMarks.COLOR);
	}

	private static void applyCamera(Skill skill,
			com.tk.gun.net.SoulAnchorInputPayload payload) {
		if (skill == null || payload == null || !payload.hasCamera()) {
			return;
		}
		if (!Double.isFinite(payload.cameraX())
				|| !Double.isFinite(payload.cameraY())
				|| !Double.isFinite(payload.cameraZ())
				|| !Float.isFinite(payload.cameraYaw())
				|| !Float.isFinite(payload.cameraPitch())) {
			return;
		}
		skill.hasCamera = true;
		skill.cameraX = payload.cameraX();
		skill.cameraY = payload.cameraY();
		skill.cameraZ = payload.cameraZ();
		skill.cameraYaw = payload.cameraYaw();
		skill.cameraPitch = payload.cameraPitch();
	}

	private static AimRay resolveAimRay(ServerPlayerEntity player, Skill skill) {
		Vec3d eye = player.getEyePos();
		if (skill != null && skill.hasCamera) {
			Vec3d camPos = new Vec3d(skill.cameraX, skill.cameraY, skill.cameraZ);
			Vec3d dir = Vec3d.fromPolar(skill.cameraPitch, skill.cameraYaw);
			if (camPos.squaredDistanceTo(eye) <= MAX_CAMERA_OFFSET_SQ
					&& dir.lengthSquared() > 1.0E-6D) {
				dir = dir.normalize();
				// Project the player's eye onto the camera ray so aiming starts
				// abeam the player rather than hitting targets behind the back.
				double forwardOffset = Math.max(0.0D,
						eye.subtract(camPos).dotProduct(dir));
				return new AimRay(camPos.add(dir.multiply(forwardOffset)), dir);
			}
		}
		return new AimRay(eye, player.getRotationVector().normalize());
	}

	private static Vec3d computeCrosshairAimPoint(ServerPlayerEntity player,
			AimRay ray) {
		ServerWorld world = player.getServerWorld();
		Vec3d start = ray.origin();
		Vec3d look = ray.direction();
		Vec3d end = start.add(look.multiply(TARGET_RANGE));
		BlockHitResult block = world.raycast(new RaycastContext(
				start, end, RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE, player));
		Vec3d best = block.getType() == HitResult.Type.MISS
				? end : block.getPos();
		double bestDistSq = start.squaredDistanceTo(best);
		Box searchBox = new Box(start, best).expand(1.0D);
		EntityHitResult hit = ProjectileUtil.raycast(
				player, start, best, searchBox,
				entity -> entity instanceof LivingEntity
						&& entity != player && entity.isAlive()
						&& !entity.isSpectator() && entity.canHit()
						&& CombatTargeting.isTargetable(entity),
				bestDistSq);
		if (hit != null && start.squaredDistanceTo(hit.getPos()) <= bestDistSq) {
			return hit.getPos();
		}
		return best;
	}

	private static LivingEntity findAimTarget(ServerPlayerEntity player,
			Skill skill) {
		ServerWorld world = player.getServerWorld();
		AimRay ray = resolveAimRay(player, skill);
		Vec3d start = ray.origin();
		Vec3d look = ray.direction();
		Vec3d end = start.add(look.multiply(TARGET_RANGE));
		BlockHitResult block = world.raycast(new RaycastContext(
				start, end, RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE, player));
		EntityHitResult hit = ProjectileUtil.raycast(
				player, start, end,
				new Box(start, end).expand(1.0D),
				entity -> entity instanceof LivingEntity
						&& entity != player && entity.isAlive()
						&& !entity.isSpectator() && entity.canHit()
						&& CombatTargeting.isTargetable(entity),
				TARGET_RANGE * TARGET_RANGE);
		double blockDistance = block.getType() == HitResult.Type.MISS
				? TARGET_RANGE : start.distanceTo(block.getPos());
		if (hit != null && hit.getEntity() instanceof LivingEntity direct
				&& start.distanceTo(hit.getPos()) <= blockDistance + 0.05D) {
			return direct;
		}
		LivingEntity nearest = null;
		double bestAngle = Math.cos(Math.toRadians(7.5D));
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity living : world.getEntitiesByClass(
				LivingEntity.class,
				new Box(start, end).expand(TARGET_RANGE * 0.25D + 2.0D),
				entity -> entity != player && entity.isAlive()
						&& !entity.isSpectator() && entity.canHit()
						&& CombatTargeting.isTargetable(entity))) {
			Vec3d center = living.getBoundingBox().getCenter();
			Vec3d delta = center.subtract(start);
			double distance = delta.length();
			if (distance < 1.0E-4D || distance > TARGET_RANGE
					|| distance > blockDistance + 0.05D) {
				continue;
			}
			double cosine = delta.multiply(1.0D / distance).dotProduct(look);
			if (cosine < bestAngle
					|| cosine == bestAngle && distance >= bestDistance) {
				continue;
			}
			bestAngle = cosine;
			bestDistance = distance;
			nearest = living;
		}
		return nearest;
	}

	private static void clearReadyTarget(ServerPlayerEntity player,
			Skill skill) {
		if (skill.targetId < 0 || !skill.targetHighlighted) {
			return;
		}
		broadcastStatus(player, skill.targetId,
				SoulAnchorStatusPayload.CLEAR_READY_TARGET, 0,
				SoulAnchorMarks.COLOR);
		skill.targetHighlighted = false;
	}

	private static void beginStage(ServerPlayerEntity player, Skill skill,
			Stage stage, int duration) {
		skill.stage = stage;
		skill.stageStart = player.getWorld().getTime();
		skill.stageEnd = skill.stageStart + duration;
		int phase = switch (stage) {
			case PLAYER_DRAG -> SoulAnchorSkillPayload.DRAG;
			case ENTITY_DRAG -> SoulAnchorSkillPayload.DRAG_ENTITY;
			case GUN_ENTITY_DRAG -> SoulAnchorSkillPayload.GUN_DRAG_ENTITY;
			case GUN_RECALL -> usesGunMotion(skill)
					? SoulAnchorSkillPayload.GUN_RECALL
					: SoulAnchorSkillPayload.RECALL;
			case GUN_SLIDING -> SoulAnchorSkillPayload.GUN_SLIDING;
			case GUN_SLIDING_TO_IDLE ->
					SoulAnchorSkillPayload.GUN_SLIDING_TO_IDLE;
			case GUN_SLIDING_TO_RUN ->
					SoulAnchorSkillPayload.GUN_SLIDING_TO_RUN;
			default -> usesGunMotion(skill) ? SoulAnchorSkillPayload.GUN_THROW
					: SoulAnchorSkillPayload.THROW;
		};
		// Keep the last authored frame alive until the authoritative END packet
		// arrives; it can cross a tick boundary after the server-side timeout.
		syncPhase(player, skill, phase, duration + 2);
	}

	private static int recallTicks(Skill skill) {
		return ENTITY_DRAG_TICKS;
	}

	private static boolean usesGunMotion(Skill skill) {
		return skill.gun && !skill.sword;
	}

	private static void syncPhase(ServerPlayerEntity player, Skill skill,
			int phase, int duration) {
		skill.lastPhase = phase;
		SoulAnchorSkillPayload payload = new SoulAnchorSkillPayload(
				player.getId(), phase, duration, skill.gun, skill.sword,
				skill.readyFromRun);
		for (ServerPlayerEntity viewer : player.getServerWorld().getPlayers()) {
			if (viewer.squaredDistanceTo(player) <= 64.0D * 64.0D) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}

	private static void finish(ServerPlayerEntity player) {
		Skill skill = SKILLS.get(player.getUuid());
		if (skill == null) {
			return;
		}
		resumeAccelerationCountdown(player, skill,
				player.getWorld().getTime());
		SKILLS.remove(player.getUuid());
		clearReadyTarget(player, skill);
		Entity anchor = player.getServerWorld().getEntityById(skill.anchorId);
		if (anchor instanceof SoulAnchorEntity soul && !soul.isRemoved()) {
			soul.discard();
		}
		SoulAnchorSkillPayload payload = new SoulAnchorSkillPayload(
				player.getId(), SoulAnchorSkillPayload.END, 0,
				skill.gun, skill.sword, skill.readyFromRun);
		for (ServerPlayerEntity viewer : player.getServerWorld().getPlayers()) {
			if (viewer.squaredDistanceTo(player) <= 64.0D * 64.0D) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}

	private static boolean isArmorStillInstalled(ServerPlayerEntity player) {
		return ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C3)
				&& ArmorUpgradeData.hasSuitPart(
						player, ArmorPartItem.Kind.T1);
	}

	private static void broadcastStatus(ServerPlayerEntity player,
			int targetEntityId, int action, int durationTicks, int color) {
		SoulAnchorStatusPayload payload = new SoulAnchorStatusPayload(
				player.getId(), targetEntityId, action, durationTicks, color);
		// Ready/target-selection feedback is part of the caster's aiming UI.
		// Target glow is a world effect and remains visible to nearby viewers.
		if (action == SoulAnchorStatusPayload.READY_TARGET
				|| action == SoulAnchorStatusPayload.CLEAR_READY_TARGET) {
			ServerPlayNetworking.send(player, payload);
			return;
		}
		for (ServerPlayerEntity viewer : player.getServerWorld().getPlayers()) {
			if (viewer.squaredDistanceTo(player) <= 64.0D * 64.0D) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}
}
