package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackPlatform;
import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.net.CombatBackpackStatusPayload;
import com.tk.gun.net.JumpBackpackPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;

/**
 * Client mirror, smart trigger, local velocity prediction, dynamic FOV stretch,
 * and velocity-driven body tilt for the jump backpack thruster.
 */
public final class JumpBackpackClientState {
	public enum Phase {
		IDLE,
		READY_TO_FLY,
		FLYING,
		HOVERING,
		FALLING,
		CLOSE,
		COOLDOWN
	}

	private static final int OPTIMISTIC_TIMEOUT_TICKS = 12;
	private static final float MAX_SPEED_FOV_BOOST = 0.07F;
	private static final float MAX_PITCH_TILT_RAD = (float) Math.toRadians(22.5D);
	private static final float MAX_ROLL_TILT_RAD = (float) Math.toRadians(12.0D);

	private static final Map<Integer, Entry> ENTRIES = new HashMap<>();
	private static final Map<Integer, ThrusterLoopSound> LOOP_SOUNDS =
			new HashMap<>();
	private static int ticks;
	private static boolean sentJumpPressed;
	private static boolean previousRollKey;
	private static int airborneTicks;
	private static boolean cancelledByRoll;
	private static float lastDirectionX;
	private static float lastDirectionZ;
	private static double predictedOriginY;
	private static int predictedThrustTicks;
	private static boolean localFlightActive;
	private static float smoothedFovScale = 1.0F;
	private static long lastFovNanos;
	private static ClientPlayerEntity lastLocalPlayer;

	private static final class Entry {
		Phase phase = Phase.IDLE;
		boolean optimistic;
		int optimisticUntil;
		float smoothedPitchRad;
		float smoothedRollRad;
		boolean flyingBackward;
	}

	public static void tick(MinecraftClient client) {
		ticks++;
		ENTRIES.values().removeIf(entry -> entry.optimistic
				&& ticks > entry.optimisticUntil);
		ClientPlayerEntity player = client.player;
		if (player == null || client.world == null) {
			if (sentJumpPressed) {
				ClientPlayNetworking.send(
						new JumpBackpackPayload(false, 0.0F, 0.0F, false));
				sentJumpPressed = false;
			}
			clearLocalFlightControls();
			lastLocalPlayer = null;
			return;
		}
		if (player != lastLocalPlayer) {
			if (lastLocalPlayer != null) {
				ENTRIES.remove(lastLocalPlayer.getId());
				JumpBackpackPlayerAnimation.clear(lastLocalPlayer);
			}
			clearLocalFlightControls();
			lastLocalPlayer = player;
		}
		if (!player.isAlive()) {
			if (sentJumpPressed) {
				ClientPlayNetworking.send(
						new JumpBackpackPayload(false, 0.0F, 0.0F, false));
				sentJumpPressed = false;
			}
			clearLocalFlightControls();
			ENTRIES.remove(player.getId());
			JumpBackpackPlayerAnimation.clear(player);
			return;
		}

		boolean jumpPressed = client.currentScreen == null
				&& client.options.jumpKey.isPressed();
		handleJumpKey(client, jumpPressed);
		predictLocalFlightVelocity(client, player, jumpPressed);
		updateBodyTiltForPlayers(client);
		updateThrusterLoopSounds(client);
		if (TkGun.holdingGun(player)) {
			// Gun rigs own every player body channel. Keep only the backpack item
			// animation active while the gun animation is rendering the player.
			JumpBackpackPlayerAnimation.clear(player);
		} else {
			JumpBackpackPlayerAnimation.apply(player, phase(player.getId()));
		}
	}

	private static void clearLocalFlightControls() {
		previousRollKey = false;
		airborneTicks = 0;
		cancelledByRoll = false;
		lastDirectionX = 0.0F;
		lastDirectionZ = 0.0F;
		localFlightActive = false;
		predictedThrustTicks = 0;
	}

	/**
	 * True when the airborne Roll/Dodge key belongs to the jump backpack
	 * thruster (either ready to ignite mid-air or already in controlled flight
	 * where repeat Roll presses are ignored), so armor dodge does not fire.
	 */
	/**
	 * Plan B weapon compatibility: non-gun hands or IDLE Kinetic Sword /
	 * Thunder Hammer may continue an already-active flight; heavy cannons or
	 * active melee attacks/skills terminate flight cleanly.
	 */
	private static boolean canContinueFlight(ClientPlayerEntity player) {
		if (!TkGun.holdingGun(player)) {
			return true;
		}
		if (!TkGun.isBasicCombatWeapon(player)) {
			return false;
		}
		GunClientState.Entry gun = GunClientState.get(player.getId());
		return gun == null || gun.state == TkGun.State.IDLE;
	}

	/** True when the local player is currently in active controlled backpack flight. */
	public static boolean isInControlledFlight(int playerId) {
		return (isActive(playerId) || localFlightActive) && !cancelledByRoll;
	}

	public static boolean consumesAirborneRollKey(MinecraftClient client) {
		if (client == null || client.player == null || client.world == null) {
			return false;
		}
		ClientPlayerEntity player = client.player;
		if (!com.tk.gun.item.ArmorUpgradeData.canUseStriderFreeFlight(player)) {
			return false;
		}
		int playerId = player.getId();
		boolean inControlledFlight = isInControlledFlight(playerId)
				&& canContinueFlight(player);
		if (inControlledFlight) {
			return true;
		}
		if (TkGun.holdingGun(player)) {
			return false;
		}
		return isAirborneIgniteReady(player, playerId);
	}

	private static boolean isAirborneIgniteReady(ClientPlayerEntity player, int playerId) {
		if (player.isOnGround()) {
			return false;
		}
		boolean clearOfGround = airborneTicks >= 2
				|| player.getVelocity().y > 0.05D
				|| player.fallDistance > 0.15F;
		if (!clearOfGround) {
			return false;
		}
		return !player.isClimbing()
				&& !player.isTouchingWater()
				&& !player.isInLava()
				&& !player.isFallFlying()
				&& !player.hasVehicle()
				&& !ArmorDressingClientState.mounted(playerId)
				&& !SoulAnchorSkillClientState.active(playerId);
	}

	/**
	 * Plan A trigger (Airborne Roll/Dodge key toggles flight, Space climbs;
	 * completely detached from Sneak / Z):
	 * <ul>
	 *   <li>Grounded Space and Roll/Dodge retain 100% vanilla jump and ground dodge.</li>
	 *   <li>Pressing Roll/Dodge while airborne ignites the thruster without
	 *       requiring or consuming roll charges.</li>
	 *   <li>Pressing Roll/Dodge again while in controlled flight cancels flight
	 *       into freefall (pressing Roll/Dodge again mid-air re-ignites).</li>
	 *   <li>During controlled flight, Space climbs, WASD steers, and releasing
	 *       Space hovers/glides.</li>
	 * </ul>
	 */
	public static void handleJumpKey(MinecraftClient client, boolean jumpPressed) {
		ClientPlayerEntity player = client.player;
		if (player == null || client.world == null) {
			return;
		}
		int playerId = player.getId();
		if (player.isOnGround()) {
			airborneTicks = 0;
		} else {
			airborneTicks++;
		}
		boolean equipped = com.tk.gun.item.ArmorUpgradeData
				.canUseStriderFreeFlight(player);
		boolean rawJumpPressed = client.currentScreen == null && jumpPressed;
		boolean rollPressed = client.currentScreen == null
				&& TkGunClient.readRollKeyDown(client);
		boolean rollRisingEdge = rollPressed && !previousRollKey;
		previousRollKey = rollPressed;

		boolean inControlledFlight = (isActive(playerId) || localFlightActive)
				&& !cancelledByRoll;
		boolean canContinue = equipped && canContinueFlight(player);
		boolean canIgniteFresh = equipped && !TkGun.holdingGun(player);

		float directionX = 0.0F;
		float directionZ = 0.0F;
		if ((canContinue || canIgniteFresh) && client.currentScreen == null) {
			float[] direction = horizontalDirection(client);
			directionX = direction[0];
			directionZ = direction[1];
		}
		boolean directionChanged = Math.abs(directionX - lastDirectionX) > 0.01F
				|| Math.abs(directionZ - lastDirectionZ) > 0.01F;

		if (inControlledFlight && !canContinue) {
			// Switched to a heavy cannon or started a melee attack/skill:
			// cleanly shut down local flight prediction and release thrust.
			if (sentJumpPressed || localFlightActive) {
				ClientPlayNetworking.send(
						new JumpBackpackPayload(false, 0.0F, 0.0F, false));
			}
			sentJumpPressed = false;
			localFlightActive = false;
			cancelledByRoll = false;
			lastDirectionX = 0.0F;
			lastDirectionZ = 0.0F;
			return;
		}

		if (canContinue && inControlledFlight && rollRisingEdge) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(false, 0.0F, 0.0F, true));
			sentJumpPressed = false;
			localFlightActive = false;
			cancelledByRoll = true;
			lastDirectionX = directionX;
			lastDirectionZ = directionZ;
			return;
		}

		boolean hasEnergy = !CombatBackpackClientState.jumpEnergyLocked(playerId)
				&& CombatBackpackClientState.jumpEnergyPixels(playerId) > 0;
		boolean shouldSendThrust = false;
		boolean freshIgnition = false;

		if (hasEnergy) {
			if (inControlledFlight && canContinue) {
				if (rawJumpPressed && !sentJumpPressed) {
					shouldSendThrust = true;
				}
			} else if (canIgniteFresh && rollRisingEdge
					&& isAirborneIgniteReady(player, playerId)) {
				shouldSendThrust = true;
				freshIgnition = true;
			}
		}

		if (shouldSendThrust) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(true, directionX, directionZ, false));
			sentJumpPressed = true;
			if (freshIgnition) {
				localFlightActive = true;
				cancelledByRoll = false;
				predictedOriginY = player.getY();
				predictedThrustTicks = 0;
			}
		} else if (canContinue && !rawJumpPressed && sentJumpPressed) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(false, directionX, directionZ, false));
			sentJumpPressed = false;
		} else if (!canContinue && sentJumpPressed) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(false, 0.0F, 0.0F, false));
			sentJumpPressed = false;
			localFlightActive = false;
		} else if (canContinue && directionChanged
				&& (sentJumpPressed || inControlledFlight)) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(rawJumpPressed && sentJumpPressed,
							directionX, directionZ, false));
		}
		lastDirectionX = directionX;
		lastDirectionZ = directionZ;
	}

	/**
	 * Mirrors the server's smooth inertial flight velocity curve on the local
	 * player so 60-240 Hz client motion aligns with 20 Hz server velocity packets
	 * without rubber-band stutter.
	 */
	private static void predictLocalFlightVelocity(MinecraftClient client,
			ClientPlayerEntity player, boolean jumpPressed) {
		int playerId = player.getId();
		Phase current = phase(playerId);
		boolean inFlight = (current == Phase.FLYING || current == Phase.READY_TO_FLY
				|| current == Phase.HOVERING
				|| (localFlightActive && current != Phase.FALLING && current != Phase.CLOSE))
				&& !cancelledByRoll
				&& canContinueFlight(player)
				&& com.tk.gun.item.ArmorUpgradeData.canUseStriderFreeFlight(player)
				&& !CombatBackpackClientState.jumpEnergyLocked(playerId)
				&& CombatBackpackClientState.jumpEnergyPixels(playerId) > 0;
		if (!inFlight || player.isOnGround() && !sentJumpPressed) {
			if (player.isOnGround()) {
				localFlightActive = false;
				predictedThrustTicks = 0;
			}
			return;
		}
		boolean directional = lastDirectionX * lastDirectionX
				+ lastDirectionZ * lastDirectionZ > 1.0E-4F;
		boolean keyHeld = sentJumpPressed && jumpPressed;
		boolean hovering = !keyHeld && !directional;
		double speedMult = predictedThrustTicks < TkGun.JUMP_BACKPACK_START_BOOST_TICKS
				? TkGun.JUMP_BACKPACK_START_SPEED_MULTIPLIER : 1.0D;
		boolean unlimitedHeight = com.tk.gun.item.ArmorUpgradeData
				.hasStriderHighEnergyEngine(player);
		double remainingLift = predictedOriginY + TkGun.JUMP_BACKPACK_MAX_HEIGHT
				- player.getY();
		double targetVy;
		if (keyHeld) {
			if (unlimitedHeight) {
				targetVy = TkGun.JUMP_BACKPACK_BOOST_RISE * speedMult;
			} else {
				double ceilingScale = MathHelper.clamp(
						remainingLift / TkGun.JUMP_BACKPACK_SOFT_CEILING_BAND,
						0.0D, 1.0D);
				targetVy = Math.max(0.0D, Math.min(
						TkGun.JUMP_BACKPACK_BOOST_RISE * speedMult * ceilingScale,
						Math.max(0.0D, remainingLift)));
			}
		} else {
			targetVy = -TkGun.JUMP_BACKPACK_HOVER_DESCENT_SPEED;
		}

		Vec3d vel = player.getVelocity();
		double nextX;
		double nextZ;
		if (directional) {
			double targetX = lastDirectionX * TkGun.JUMP_BACKPACK_HORIZONTAL_SPEED * speedMult;
			double targetZ = lastDirectionZ * TkGun.JUMP_BACKPACK_HORIZONTAL_SPEED * speedMult;
			nextX = MathHelper.lerp(TkGun.JUMP_BACKPACK_HORIZONTAL_ACCEL, vel.x, targetX);
			nextZ = MathHelper.lerp(TkGun.JUMP_BACKPACK_HORIZONTAL_ACCEL, vel.z, targetZ);
		} else {
			double hSpeed = vel.horizontalLength();
			if (hSpeed * TkGun.JUMP_BACKPACK_HOVER_DRAG <= TkGun.JUMP_BACKPACK_HOVER_STOP_SPEED) {
				nextX = 0.0D;
				nextZ = 0.0D;
			} else {
				nextX = vel.x * TkGun.JUMP_BACKPACK_HOVER_DRAG;
				nextZ = vel.z * TkGun.JUMP_BACKPACK_HOVER_DRAG;
			}
		}
		double vyAlpha = keyHeld
				? TkGun.JUMP_BACKPACK_VERTICAL_ACCEL_UP
				: TkGun.JUMP_BACKPACK_VERTICAL_ACCEL_DOWN;
		double nextY = MathHelper.lerp(vyAlpha, vel.y, targetVy);
		if (!unlimitedHeight && remainingLift <= 0.0D && nextY > 0.0D) {
			nextY = 0.0D;
		}
		player.setVelocity(nextX, nextY, nextZ);
		if (!hovering) {
			predictedThrustTicks++;
		}
	}

	private static void updateBodyTiltForPlayers(MinecraftClient client) {
		if (client.world == null || ENTRIES.isEmpty()) {
			return;
		}
		for (Map.Entry<Integer, Entry> pair : ENTRIES.entrySet()) {
			Entry entry = pair.getValue();
			if (!(client.world.getEntityById(pair.getKey())
					instanceof AbstractClientPlayerEntity entity)) {
				continue;
			}
			float targetPitch = 0.0F;
			float targetRoll = 0.0F;
			if (entry.phase == Phase.FLYING || entry.phase == Phase.READY_TO_FLY) {
				Vec3d vel = entity.getVelocity();
				double yawRad = Math.toRadians(entity.getBodyYaw());
				double fwdX = -Math.sin(yawRad);
				double fwdZ = Math.cos(yawRad);
				double rightX = -Math.cos(yawRad);
				double rightZ = -Math.sin(yawRad);
				double forwardSpeed = vel.x * fwdX + vel.z * fwdZ;
				double rightSpeed = vel.x * rightX + vel.z * rightZ;
				entry.flyingBackward = entry.flyingBackward
						? forwardSpeed < -0.05D
						: forwardSpeed < -0.15D;
				double normFwd = MathHelper.clamp(
						forwardSpeed / TkGun.JUMP_BACKPACK_HORIZONTAL_SPEED, -1.0D, 1.0D);
				double normRight = MathHelper.clamp(
						rightSpeed / TkGun.JUMP_BACKPACK_HORIZONTAL_SPEED, -1.0D, 1.0D);
				// In PlayerAnimator setupRotations (+Y up, -Z forward, +X right),
				// Axis.XP(+theta) tilts the head toward +Z (backward), so negate
				// forward speed: forward flight leans forward (-22.5 deg), backward
				// flight leans backward (+22.5 deg).
				targetPitch = (float) (-normFwd * MAX_PITCH_TILT_RAD);
				targetRoll = (float) (-normRight * MAX_ROLL_TILT_RAD);
			} else {
				entry.flyingBackward = false;
			}
			entry.smoothedPitchRad = MathHelper.lerp(0.28F, entry.smoothedPitchRad, targetPitch);
			entry.smoothedRollRad = MathHelper.lerp(0.28F, entry.smoothedRollRad, targetRoll);
		}
	}

	public static boolean isFlyingBackward(int playerId) {
		Entry entry = ENTRIES.get(playerId);
		return entry != null && entry.flyingBackward;
	}

	public static float bodyPitchTiltRad(int playerId) {
		Entry entry = ENTRIES.get(playerId);
		return entry == null ? 0.0F : entry.smoothedPitchRad;
	}

	public static float bodyRollTiltRad(int playerId) {
		Entry entry = ENTRIES.get(playerId);
		return entry == null ? 0.0F : entry.smoothedRollRad;
	}

	/**
	 * Frame-rate-independent subtle FOV stretch (+0%..+7%) proportional to
	 * horizontal thrust speed while actively flying with the jump thruster.
	 */
	public static double fovScale(MinecraftClient client) {
		float target = 1.0F;
		if (client != null && client.player != null) {
			Phase current = phase(client.player.getId());
			if ((current == Phase.FLYING || current == Phase.READY_TO_FLY)
					&& canContinueFlight(client.player)) {
				double hSpeed = client.player.getVelocity().horizontalLength();
				double factor = MathHelper.clamp(
						hSpeed / (TkGun.JUMP_BACKPACK_HORIZONTAL_SPEED * 1.1D),
						0.0D, 1.0D);
				target = 1.0F + (float) (factor * MAX_SPEED_FOV_BOOST);
			}
		}
		long now = System.nanoTime();
		if (lastFovNanos == 0L) {
			smoothedFovScale = target;
		} else {
			double dt = Math.max(0.0D, Math.min(0.1D, (now - lastFovNanos) * 1.0E-9D));
			double alpha = 1.0D - Math.exp(-dt * 10.0D);
			smoothedFovScale += (float) ((target - smoothedFovScale) * alpha);
		}
		lastFovNanos = now;
		return smoothedFovScale;
	}

	private static float[] horizontalDirection(MinecraftClient client) {
		float forward = (client.options.forwardKey.isPressed() ? 1.0F : 0.0F)
				- (client.options.backKey.isPressed() ? 1.0F : 0.0F);
		float sideways = (client.options.leftKey.isPressed() ? 1.0F : 0.0F)
				- (client.options.rightKey.isPressed() ? 1.0F : 0.0F);
		if (Math.abs(forward) < 0.01F && Math.abs(sideways) < 0.01F) {
			return new float[]{0.0F, 0.0F};
		}
		double yaw = Math.toRadians(SprintDirectionCorrection
				.movementCameraYaw(client));
		double lookX = -Math.sin(yaw);
		double lookZ = Math.cos(yaw);
		double leftX = Math.cos(yaw);
		double leftZ = Math.sin(yaw);
		double x = lookX * forward + leftX * sideways;
		double z = lookZ * forward + leftZ * sideways;
		double length = Math.sqrt(x * x + z * z);
		if (length < 1.0E-5D) {
			return new float[]{0.0F, 0.0F};
		}
		return new float[]{(float) (x / length), (float) (z / length)};
	}

	public static void applyStatus(int playerId, int statusPhase, int remainingTicks) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null
				|| !(client.world.getEntityById(playerId)
						instanceof AbstractClientPlayerEntity)) {
			return;
		}
		Entry entry = ENTRIES.computeIfAbsent(playerId, ignored -> new Entry());
		Phase next = switch (statusPhase) {
			case CombatBackpackStatusPayload.PHASE_READY_TO_FLY -> Phase.READY_TO_FLY;
			case CombatBackpackStatusPayload.PHASE_FLYING -> Phase.FLYING;
			case CombatBackpackStatusPayload.PHASE_HOVERING -> Phase.HOVERING;
			case CombatBackpackStatusPayload.PHASE_FALLING -> Phase.FALLING;
			case CombatBackpackStatusPayload.PHASE_CLOSE -> Phase.CLOSE;
			case CombatBackpackStatusPayload.PHASE_COOLDOWN -> Phase.COOLDOWN;
			default -> Phase.IDLE;
		};
		if (entry.phase != next) {
			entry.phase = next;
		}
		entry.optimistic = false;
		if (client.player != null && client.player.getId() == playerId) {
			if (next == Phase.IDLE || next == Phase.CLOSE || next == Phase.COOLDOWN) {
				localFlightActive = false;
				predictedThrustTicks = 0;
				sentJumpPressed = false;
				cancelledByRoll = false;
			} else if (next == Phase.FALLING) {
				localFlightActive = false;
			}
		}
		if (client.world.getEntityById(playerId)
				instanceof AbstractClientPlayerEntity player) {
			if (TkGun.holdingGun(player) || !player.isAlive()) {
				JumpBackpackPlayerAnimation.clear(player);
			} else {
				JumpBackpackPlayerAnimation.apply(player, next);
			}
		}
		if (next == Phase.IDLE) {
			ENTRIES.remove(playerId);
		}
	}

	public static boolean isActive(int playerId) {
		Phase phase = phase(playerId);
		return phase == Phase.READY_TO_FLY || phase == Phase.FLYING
				|| phase == Phase.HOVERING || phase == Phase.FALLING;
	}

	/**
	 * True while the jump thruster nozzles are actively burning fuel
	 * (ignition, powered flight, special weapon thrust, or sustained hover).
	 */
	public static boolean isThrusterFiring(int playerId) {
		Phase phase = phase(playerId);
		return phase == Phase.READY_TO_FLY || phase == Phase.FLYING
				|| phase == Phase.HOVERING;
	}

	private static void updateThrusterLoopSounds(MinecraftClient client) {
		if (client == null || client.world == null || client.getSoundManager() == null) {
			return;
		}
		LOOP_SOUNDS.values().removeIf(ThrusterLoopSound::isDone);
		for (Map.Entry<Integer, Entry> pair : ENTRIES.entrySet()) {
			int entityId = pair.getKey();
			if (!isThrusterFiring(entityId)) {
				continue;
			}
			if (!(client.world.getEntityById(entityId)
					instanceof AbstractClientPlayerEntity entity)
					|| !entity.isAlive()) {
				continue;
			}
			ThrusterLoopSound existing = LOOP_SOUNDS.get(entityId);
			if (existing == null || existing.isDone()
					|| !client.getSoundManager().isPlaying(existing)) {
				ThrusterLoopSound sound = new ThrusterLoopSound(entity);
				LOOP_SOUNDS.put(entityId, sound);
				client.getSoundManager().play(sound);
			}
		}
	}

	private static final class ThrusterLoopSound extends MovingSoundInstance {
		private final AbstractClientPlayerEntity player;
		private final int playerId;

		private ThrusterLoopSound(AbstractClientPlayerEntity player) {
			super(SoundEvent.of(TkGun.SND_THRUSTER_LOOP), SoundCategory.PLAYERS,
					SoundInstance.createRandom());
			this.player = player;
			this.playerId = player.getId();
			this.repeat = true;
			this.repeatDelay = 0;
			this.volume = 0.08F;
			this.pitch = 1.0F;
			this.x = player.getX();
			this.y = player.getY() + 0.8D;
			this.z = player.getZ();
		}

		@Override
		public boolean shouldAlwaysPlay() {
			return true;
		}

		@Override
		public void tick() {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client == null || client.world == null
					|| player.isRemoved() || !player.isAlive()
					|| client.world.getEntityById(playerId) != player) {
				setDone();
				return;
			}
			this.x = player.getX();
			this.y = player.getY() + 0.8D;
			this.z = player.getZ();
			if (isThrusterFiring(playerId)) {
				boolean hovering = phase(playerId) == Phase.HOVERING;
				double horizontalSpeed = player.getVelocity().horizontalLength();
				float targetVolume = hovering ? 0.28F : 0.44F;
				float targetPitch = hovering
						? 0.88F
						: (float) MathHelper.clamp(
								0.98D + horizontalSpeed * 0.16D, 0.96D, 1.14D);
				this.volume = MathHelper.lerp(0.32F, this.volume, targetVolume);
				this.pitch = MathHelper.lerp(0.25F, this.pitch, targetPitch);
			} else {
				this.volume -= 0.15F;
				if (this.volume <= 0.01F) {
					this.volume = 0.0F;
					setDone();
				}
			}
		}
	}

	/**
	 * The backpack owns the fallen pose while thrust is active, including a
	 * sneak-cancelled descent. The sneak key is only a control input there and
	 * must not add the vanilla crouch pose over the authored falling clip.
	 */
	public static boolean suppressSneakPose(int playerId) {
		return isActive(playerId) || localFlightActive;
	}

	public static Phase phase(int playerId) {
		Entry entry = ENTRIES.get(playerId);
		return entry == null ? Phase.IDLE : entry.phase;
	}

	public static void reset(int playerId) {
		ENTRIES.remove(playerId);
		ThrusterLoopSound sound = LOOP_SOUNDS.remove(playerId);
		MinecraftClient client = MinecraftClient.getInstance();
		if (sound != null && client != null && client.getSoundManager() != null) {
			client.getSoundManager().stop(sound);
		}
		if (client != null && client.world != null
				&& client.world.getEntityById(playerId)
						instanceof AbstractClientPlayerEntity player) {
			JumpBackpackPlayerAnimation.clear(player);
		}
	}

	public static void resetAll() {
		ENTRIES.clear();
		MinecraftClient client = MinecraftClient.getInstance();
		if (client != null && client.getSoundManager() != null) {
			for (ThrusterLoopSound sound : LOOP_SOUNDS.values()) {
				client.getSoundManager().stop(sound);
			}
		}
		LOOP_SOUNDS.clear();
		JumpBackpackPlayerAnimation.clearAll();
		sentJumpPressed = false;
		clearLocalFlightControls();
		lastLocalPlayer = null;
		smoothedFovScale = 1.0F;
		lastFovNanos = 0L;
	}

	private JumpBackpackClientState() {
	}
}
