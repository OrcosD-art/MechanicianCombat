package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackUpgradeData;
import com.tk.gun.item.CombatBackpackItem;
import com.tk.gun.net.CombatBackpackStatusPayload;
import com.tk.gun.net.JumpBackpackPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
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
		FALLING,
		CLOSE,
		COOLDOWN
	}

	private static final int OPTIMISTIC_TIMEOUT_TICKS = 12;
	private static final float MAX_SPEED_FOV_BOOST = 0.07F;
	private static final float MAX_PITCH_TILT_RAD = (float) Math.toRadians(22.5D);
	private static final float MAX_ROLL_TILT_RAD = (float) Math.toRadians(12.0D);

	private static final Map<Integer, Entry> ENTRIES = new HashMap<>();
	private static int ticks;
	private static boolean sentJumpPressed;
	private static boolean previousJumpKey;
	private static boolean previousSneakKey;
	private static int groundJumpHoldTicks;
	private static int lastHoldCountTick = -1;
	private static boolean jumpStartedOnGround;
	private static float lastDirectionX;
	private static float lastDirectionZ;
	private static double predictedOriginY;
	private static int predictedThrustTicks;
	private static boolean localFlightActive;
	private static float smoothedFovScale = 1.0F;
	private static long lastFovNanos;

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
			previousJumpKey = false;
			previousSneakKey = false;
			groundJumpHoldTicks = 0;
			jumpStartedOnGround = false;
			lastDirectionX = 0.0F;
			lastDirectionZ = 0.0F;
			localFlightActive = false;
			predictedThrustTicks = 0;
			return;
		}

		boolean jumpPressed = client.currentScreen == null
				&& client.options.jumpKey.isPressed();
		handleJumpKey(client, jumpPressed);
		predictLocalFlightVelocity(client, player, jumpPressed);
		updateBodyTiltForPlayers(client);
		if (TkGun.holdingGun(player)) {
			// Gun rigs own every player body channel. Keep only the backpack item
			// animation active while the gun animation is rendering the player.
			JumpBackpackPlayerAnimation.clear(player.getUuid());
		} else {
			JumpBackpackPlayerAnimation.apply(player, phase(player.getId()));
		}
	}

	/**
	 * Smart trigger:
	 * <ul>
	 *   <li>Short Space tap on the ground performs a normal vanilla jump without
	 *       accidentally firing the thruster over 1-block steps.</li>
	 *   <li>Holding Space continuously for {@code >= 4} ticks from a ground jump,
	 *       or pressing Space again while already airborne (double-jump / post-Shift
	 *       mid-air re-ignition), ignites the thruster cleanly.</li>
	 * </ul>
	 */
	public static void handleJumpKey(MinecraftClient client, boolean jumpPressed) {
		ClientPlayerEntity player = client.player;
		if (player == null || client.world == null) {
			return;
		}
		int playerId = player.getId();
		boolean equipped = BackpackUpgradeData.canUseJumpThruster(
				CombatBackpackItem.equippedStack(player));
		boolean rawPressed = client.currentScreen == null && jumpPressed;
		boolean risingEdge = rawPressed && !previousJumpKey;
		previousJumpKey = rawPressed;
		boolean eligible = equipped && !TkGun.holdingGun(player);
		boolean sneakPressed = client.currentScreen == null
				&& client.options.sneakKey.isPressed();
		boolean sneakRisingEdge = sneakPressed && !previousSneakKey;
		previousSneakKey = sneakPressed;

		float directionX = 0.0F;
		float directionZ = 0.0F;
		if (eligible && client.currentScreen == null) {
			float[] direction = horizontalDirection(client);
			directionX = direction[0];
			directionZ = direction[1];
		}
		boolean directionChanged = Math.abs(directionX - lastDirectionX) > 0.01F
				|| Math.abs(directionZ - lastDirectionZ) > 0.01F;

		if (eligible && sneakRisingEdge && isActive(playerId)) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(false, 0.0F, 0.0F, true));
			sentJumpPressed = false;
			localFlightActive = false;
			groundJumpHoldTicks = 0;
			jumpStartedOnGround = false;
			lastDirectionX = directionX;
			lastDirectionZ = directionZ;
			return;
		}

		boolean hasEnergy = !CombatBackpackClientState.jumpEnergyLocked(playerId)
				&& CombatBackpackClientState.jumpEnergyPixels(playerId) > 0;
		boolean activeFlight = isActive(playerId);
		boolean shouldIgnite = false;

		if (eligible && rawPressed && !sentJumpPressed) {
			if (risingEdge) {
				if (!player.isOnGround() || activeFlight) {
					// Airborne double-jump OR mid-air re-ignition after Shift cancel
					jumpStartedOnGround = false;
					groundJumpHoldTicks = 0;
					shouldIgnite = hasEnergy;
				} else {
					// Ground press: let vanilla jump first; ignite only if held >= 4 ticks
					jumpStartedOnGround = true;
					groundJumpHoldTicks = 1;
					lastHoldCountTick = ticks;
				}
			} else if (jumpStartedOnGround && hasEnergy && lastHoldCountTick != ticks) {
				lastHoldCountTick = ticks;
				groundJumpHoldTicks++;
				if (groundJumpHoldTicks >= TkGun.JUMP_BACKPACK_GROUND_HOLD_IGNITE_TICKS) {
					jumpStartedOnGround = false;
					groundJumpHoldTicks = 0;
					shouldIgnite = true;
				}
			}
		} else if (!rawPressed) {
			groundJumpHoldTicks = 0;
			jumpStartedOnGround = false;
		}

		if (shouldIgnite) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(true, directionX, directionZ, false));
			sentJumpPressed = true;
			if (!localFlightActive) {
				localFlightActive = true;
				predictedOriginY = player.getY();
				predictedThrustTicks = 0;
			}
		} else if (eligible && !rawPressed && sentJumpPressed) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(false, directionX, directionZ, false));
			sentJumpPressed = false;
		} else if (!eligible && sentJumpPressed) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(false, 0.0F, 0.0F, false));
			sentJumpPressed = false;
			localFlightActive = false;
		} else if (eligible && directionChanged
				&& (sentJumpPressed || activeFlight)) {
			ClientPlayNetworking.send(
					new JumpBackpackPayload(rawPressed && sentJumpPressed,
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
				|| (localFlightActive && current != Phase.FALLING && current != Phase.CLOSE))
				&& !TkGun.holdingGun(player)
				&& BackpackUpgradeData.canUseJumpThruster(
						CombatBackpackItem.equippedStack(player))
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
		boolean unlimitedHeight = com.tk.gun.ArmorAbilities.hasBootThruster(player);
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
					&& !TkGun.holdingGun(client.player)) {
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
			} else if (next == Phase.FALLING) {
				localFlightActive = false;
			}
		}
		if (client.world.getEntityById(playerId)
				instanceof AbstractClientPlayerEntity player) {
			if (TkGun.holdingGun(player)) {
				JumpBackpackPlayerAnimation.clear(player.getUuid());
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
				|| phase == Phase.FALLING;
	}

	/**
	 * The backpack owns the fallen pose while thrust is active, including a
	 * sneak-cancelled descent. The sneak key is only a control input there and
	 * must not add the vanilla crouch pose over the authored falling clip.
	 */
	public static boolean suppressSneakPose(int playerId) {
		return isActive(playerId);
	}

	public static Phase phase(int playerId) {
		Entry entry = ENTRIES.get(playerId);
		return entry == null ? Phase.IDLE : entry.phase;
	}

	public static void reset(int playerId) {
		ENTRIES.remove(playerId);
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world != null
				&& client.world.getEntityById(playerId)
						instanceof AbstractClientPlayerEntity player) {
			JumpBackpackPlayerAnimation.clear(player.getUuid());
		}
	}

	public static void resetAll() {
		ENTRIES.clear();
		JumpBackpackPlayerAnimation.clearAll();
		sentJumpPressed = false;
		previousJumpKey = false;
		previousSneakKey = false;
		groundJumpHoldTicks = 0;
		lastHoldCountTick = -1;
		jumpStartedOnGround = false;
		lastDirectionX = 0.0F;
		lastDirectionZ = 0.0F;
		localFlightActive = false;
		predictedThrustTicks = 0;
		smoothedFovScale = 1.0F;
		lastFovNanos = 0L;
	}

	private JumpBackpackClientState() {
	}
}
