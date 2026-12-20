package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;

/**
 * Built-in shoulder camera used only when ShoulderSurfing is absent.
 *
 * <p>The camera owns a separate yaw/pitch pair. Mouse deltas update those
 * angles instead of the player's rotation, while {@link GunCamera} decides
 * when the body should follow the camera or track the crosshair.
 */
public final class FallbackShoulderCamera {
	private static final boolean SHOULDER_SURFING_INSTALLED =
			FabricLoader.getInstance().isModLoaded("shouldersurfing");
	private static final double DEFAULT_DISTANCE = 4.6D;
	private static final double DEFAULT_SIDE = 1.505D;
	private static final double DEFAULT_HEIGHT = 0.33D;
	private static final double AIM_DISTANCE = 3.75D;
	private static final double AIM_SIDE = 1.345D;
	private static final double AIM_HEIGHT = 0.27D;
	private static final double ACTION_DISTANCE = 4.95D;
	private static final double ACTION_SIDE = 1.405D;
	private static final double ACTION_HEIGHT = 0.47D;
	private static final double TRANSITION_SECONDS = 0.10D;
	private static final double COLLISION_MARGIN = 0.15D;

	private static boolean active;
	private static boolean initialized;
	private static boolean stationMode;
	private static float cameraYaw;
	private static float cameraPitch;
	private static double distance = DEFAULT_DISTANCE;
	private static double side = DEFAULT_SIDE;
	private static double height = DEFAULT_HEIGHT;

	public record Pose(Vec3d position, float yaw, float pitch) {
	}

	public static boolean isFallbackActive(MinecraftClient client) {
		return active && isEligible(client);
	}

	public static boolean usesFallback(MinecraftClient client) {
		return isCameraEligible(client);
	}

	private static boolean isCameraEligible(MinecraftClient client) {
		return stationMode && isStationEligible(client)
				|| !SHOULDER_SURFING_INSTALLED && isEligible(client);
	}

	private static boolean isStationEligible(MinecraftClient client) {
		return client != null
				&& client.player != null
				&& !client.player.isSpectator()
				&& ArmorDressingClientState.holdsCameraSession(
						client.player.getId())
				&& client.options.getPerspective()
						== Perspective.THIRD_PERSON_BACK;
	}

	private static boolean isEligible(MinecraftClient client) {
		return client != null
				&& client.player != null
				&& !client.player.isSpectator()
				&& !stationMode
				&& !ArmorDressingClientState.locksInput(
						client.player.getId())
				&& TkGun.holdingGun(client.player)
				&& client.options.getPerspective() == Perspective.THIRD_PERSON_BACK;
	}

	public static void enterStation(MinecraftClient client) {
		if (client == null || client.player == null
				|| client.gameRenderer == null || stationMode) {
			return;
		}
		stationMode = true;
		active = true;
		initialized = true;
		cameraYaw = client.gameRenderer.getCamera().getYaw();
		cameraPitch = client.gameRenderer.getCamera().getPitch();
		distance = DEFAULT_DISTANCE;
		side = DEFAULT_SIDE;
		height = DEFAULT_HEIGHT;
	}

	public static void tickStation(MinecraftClient client) {
		if (stationMode) {
			tick(client);
		}
	}

	public static void leaveStation(MinecraftClient client) {
		if (!stationMode) {
			return;
		}
		stationMode = false;
		leave(client);
	}

	public static void tick(MinecraftClient client) {
		if (stationMode && !isStationEligible(client)) {
			leave(client);
			return;
		}
		if (!usesFallback(client)) {
			if (active) {
				leave(client);
			}
			return;
		}
		if (!initialized) {
			cameraYaw = client.player.getYaw();
			cameraPitch = client.player.getPitch();
			distance = DEFAULT_DISTANCE;
			side = DEFAULT_SIDE;
			height = DEFAULT_HEIGHT;
			initialized = true;
		}
		active = true;

		double targetDistance = DEFAULT_DISTANCE;
		double targetSide = DEFAULT_SIDE;
		double targetHeight = DEFAULT_HEIGHT;
		if (!stationMode) {
			boolean aiming = GunCamera.aiming(client);
			boolean focusing = GunClientState.focusish(
					client.player.getId());
			GunClientState.Entry state =
					GunClientState.get(client.player.getId());
			boolean action = state != null && state.state.isDodgeMotion();
			if (action) {
				targetDistance = ACTION_DISTANCE;
				targetSide = ACTION_SIDE;
				targetHeight = ACTION_HEIGHT;
			} else if (aiming || focusing) {
				targetDistance = AIM_DISTANCE;
				targetSide = AIM_SIDE;
				targetHeight = AIM_HEIGHT;
			}
		}

		double frameDelta = Math.min(0.25D,
				Math.max(0.0D, client.getRenderTickCounter().getLastFrameDuration() / 20.0D));
		double blend = 1.0D - Math.exp(-frameDelta / TRANSITION_SECONDS);
		distance += (targetDistance - distance) * blend;
		side += (targetSide - side) * blend;
		height += (targetHeight - height) * blend;
	}

	/** Applies mouse deltas to the fallback camera and prevents vanilla body rotation. */
	public static boolean turn(ClientPlayerEntity player, double deltaX, double deltaY) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!active || !initialized || client.player != player
				|| !isCameraEligible(client)) {
			return false;
		}
		cameraYaw = MathHelper.wrapDegrees(
				cameraYaw + (float) deltaX * 0.15F);
		cameraPitch = MathHelper.clamp(
				cameraPitch + (float) deltaY * 0.15F, -90.0F, 90.0F);
		if (stationMode) {
			// Orbit the workstation camera without feeding mouse yaw back into
			// the player entity or its animated body and head.
			return true;
		}
		player.setHeadYaw(cameraYaw);
		player.setPitch(cameraPitch);
		if (ShoulderCouplingState.shouldCoupleCamera(client)) {
			player.setYaw(cameraYaw);
			player.setBodyYaw(cameraYaw);
		}
		return true;
	}

	public static Pose computePose(BlockView view, Entity focusedEntity, float tickDelta) {
		if (!active || !initialized || !(focusedEntity instanceof ClientPlayerEntity player)) {
			return null;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != player || !isCameraEligible(client)) {
			return null;
		}

		Vec3d look = Vec3d.fromPolar(cameraPitch, cameraYaw);
		double yawRadians = Math.toRadians(cameraYaw);
		Vec3d right = new Vec3d(-Math.cos(yawRadians), 0.0D, -Math.sin(yawRadians));
		Vec3d interpolated = player.getLerpedPos(tickDelta);
		Vec3d eye = interpolated.add(0.0D, player.getEyeHeight(player.getPose()), 0.0D);

		// Looking upward widens the lateral shoulder offset slightly and trims extra
		// vertical height so the character stays cleanly to the left of the crosshair.
		double upFactor = MathHelper.clamp((-cameraPitch - 15.0D) / 60.0D, 0.0D, 1.0D);
		double effectiveSide = side + upFactor * 0.35D;
		double effectiveHeight = height * (1.0D - upFactor * 0.55D);

		// Step 1: lateral + vertical shoulder offset clipped independently so ground
		// collisions beneath the camera never collapse the side offset back into the player.
		Vec3d rawPivot = eye
				.add(right.multiply(effectiveSide))
				.add(0.0D, effectiveHeight, 0.0D);
		Vec3d pivot = clipSegment(view, player, eye, rawPivot);

		// Step 2: backward pullback from the shoulder pivot along -look.
		Vec3d rawDesired = pivot.subtract(look.multiply(distance));
		Vec3d desired = clipSegment(view, player, pivot, rawDesired);

		// Step 3: when looking sharply upward and terrain clips the pullback downward,
		// test a ground-skimming rear position so the camera glides above the floor
		// beside the player instead of collapsing underneath the torso.
		if (cameraPitch < -15.0F && desired.squaredDistanceTo(rawDesired) > 0.04D) {
			double minFloorY = interpolated.y + 0.35D;
			double hitDist = pivot.distanceTo(desired);
			if (hitDist < distance * 0.72D && rawDesired.y < minFloorY) {
				Vec3d horizBack = new Vec3d(-look.x, 0.0D, -look.z);
				if (horizBack.lengthSquared() < 1.0E-5D) {
					horizBack = Vec3d.fromPolar(0.0F, cameraYaw).multiply(-1.0D);
				} else {
					horizBack = horizBack.normalize();
				}
				double horizPull = Math.max(1.6D,
						distance * (0.45D + 0.35D * (1.0D - upFactor)));
				Vec3d skimTarget = new Vec3d(
						pivot.x + horizBack.x * horizPull,
						minFloorY,
						pivot.z + horizBack.z * horizPull);
				Vec3d skimSafe = clipSegment(view, player, pivot, skimTarget);
				if (skimSafe.squaredDistanceTo(eye) > desired.squaredDistanceTo(eye)) {
					desired = skimSafe;
				}
			}
		}

		return new Pose(desired, cameraYaw, cameraPitch);
	}

	private static Vec3d clipSegment(BlockView view, Entity player,
			Vec3d from, Vec3d to) {
		Vec3d delta = to.subtract(from);
		double len = delta.length();
		if (len <= 1.0E-5D) {
			return to;
		}
		BlockHitResult hit = view.raycast(new RaycastContext(
				from, to, RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE, player));
		if (hit.getType() != HitResult.Type.MISS) {
			double safeDistance = Math.max(0.0D,
					from.distanceTo(hit.getPos()) - COLLISION_MARGIN);
			return from.add(delta.multiply(safeDistance / len));
		}
		return to;
	}

	/**
	 * Hides only the local player model in third-person when tight wall/floor
	 * camera pinches or extreme upward pitches would otherwise put the player
	 * silhouette directly over the center crosshair.
	 */
	public static boolean shouldHideLocalPlayer(
			AbstractClientPlayerEntity player, float tickDelta) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player != player
				|| client.options.getPerspective().isFirstPerson()
				|| ArmorDressingClientState.holdsCameraSession(player.getId())) {
			return false;
		}
		var camera = client.gameRenderer.getCamera();
		Vec3d camPos = camera.getPos();
		Vec3d pos = player.getLerpedPos(tickDelta);
		double entityHeight = player.getHeight();
		Vec3d torso = pos.add(0.0D, entityHeight * 0.58D, 0.0D);
		Vec3d eye = pos.add(0.0D, player.getEyeHeight(player.getPose()), 0.0D);
		if (camPos.squaredDistanceTo(torso) < 1.45D * 1.45D
				|| camPos.squaredDistanceTo(eye) < 1.30D * 1.30D) {
			return true;
		}
		if (camera.getPitch() < -35.0F) {
			Vec3d camLook = Vec3d.fromPolar(camera.getPitch(), camera.getYaw());
			Box selfBox = new Box(
					pos.x - 0.62D, pos.y - 0.05D, pos.z - 0.62D,
					pos.x + 0.62D, pos.y + entityHeight + 0.25D, pos.z + 0.62D);
			if (selfBox.contains(camPos)
					|| selfBox.raycast(camPos,
							camPos.add(camLook.multiply(6.0D))).isPresent()) {
				return true;
			}
		}
		return false;
	}

	public static void leave(MinecraftClient client) {
		if (active && initialized && client.player != null
				&& !ArmorDressingClientState.holdsCameraSession(
						client.player.getId())) {
			// Preserve the visible camera direction when returning to vanilla controls.
			client.player.setYaw(cameraYaw);
			client.player.setPitch(cameraPitch);
			client.player.setHeadYaw(cameraYaw);
			client.player.setBodyYaw(cameraYaw);
			client.player.prevYaw = cameraYaw;
			client.player.prevPitch = cameraPitch;
		}
		active = false;
		initialized = false;
		stationMode = false;
	}

	public static float cameraYaw() {
		return cameraYaw;
	}

	public static float cameraPitch() {
		return cameraPitch;
	}

	private FallbackShoulderCamera() {
	}
}
