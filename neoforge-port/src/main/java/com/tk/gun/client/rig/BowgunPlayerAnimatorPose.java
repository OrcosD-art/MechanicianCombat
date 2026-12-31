package com.tk.gun.client.rig;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tk.gun.TkGun;
import com.tk.gun.client.PlayerLocomotionAnimation;
import com.tk.gun.client.SoulAnchorSkillClientState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure GeckoLib-to-vanilla {@link PlayerEntityModel} pose bridge.
 *
 * <p>Consumes evaluated GeckoLib bone poses from {@link BowgunRigRenderer} and
 * {@link PlayerLocomotionRigRenderer} and writes them directly onto the vanilla
 * {@link PlayerEntityModel} parts inside {@code PlayerModelPoseMixin}, removing
 * any runtime dependency on PlayerAnimator while preserving full vanilla skin,
 * mechanician armor, backpack, and third-party equipment rendering.
 */
public final class BowgunPlayerAnimatorPose {
	public enum TransformKind {
		POSITION,
		ROTATION
	}

	private static final boolean TRACE =
			System.getProperty("mechaniciancombat.posebridge") != null;
	private static final Set<String> TRACED_PARTS = ConcurrentHashMap.newKeySet();
	private static final Map<Integer, PoseSnapshot> POSES = new ConcurrentHashMap<>();
	private static final Set<String> REQUIRED_UPPER_CHANNELS = Set.of(
			"body.rotation", "body.position",
			"chest.rotation", "chest.position",
			"head.rotation", "head.position",
			"arm_left.rotation", "arm_left.position",
			"arm_right.rotation", "arm_right.position");
	private static final Set<String> REQUIRED_POSE_BONES = Set.of(
			"body", "chest", "head", "arm_left", "arm_right",
			"leg_left", "leg_right");
	private static ClientWorld cachedWorld;
	private static final Map<Identifier, Map<String, Set<String>>> ANIMATION_CHANNELS =
			new ConcurrentHashMap<>();
	/** Active entity id currently inside PlayerEntityRenderer.render (guards 1st-person hands). */
	private static int renderingPlayerId = -1;

	private BowgunPlayerAnimatorPose() {
	}

	public static void register() {
		TkGun.LOGGER.info("[mechaniciancombat] 已启用纯 GeckoLib 原版玩家姿势桥接（无 PlayerAnimator 依赖）");
	}

	public static void beginPlayerRender(int playerId) {
		renderingPlayerId = playerId;
	}

	public static void endPlayerRender() {
		renderingPlayerId = -1;
	}

	public static boolean isInPlayerRender(int playerId) {
		return renderingPlayerId == playerId;
	}

	public static void capture(int playerId, Identifier animationResource,
			Map<String, BonePose> pose, Set<String> activeAnimations) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (cachedWorld != client.world) {
			POSES.clear();
			cachedWorld = client.world;
		}
		long gameTime = client.world == null ? 0L : client.world.getTime();
		Set<String> channels = new HashSet<>();
		Map<String, Set<String>> knownChannels = channels(animationResource);
		for (String animation : activeAnimations) {
			channels.addAll(knownChannels.getOrDefault(animation, Set.of()));
		}
		channels.addAll(REQUIRED_UPPER_CHANNELS);
		SoulAnchorSkillClientState.Entry anchor =
				SoulAnchorSkillClientState.get(playerId);
		if (SoulAnchorSkillClientState.ready(playerId)
				|| anchor != null && !anchor.gunHeld()) {
			channels.remove("head.rotation");
		}
		BonePose chest = pose.get("chest");
		if (chest != null && chest.y() != 0.0F) {
			channels.add("chest.position");
		}
		Map<String, BonePose> stablePose = pose;
		Set<String> stableChannels = channels;
		PoseSnapshot previous = POSES.get(playerId);
		if (com.tk.gun.client.LocomotionIsolationDebug
				.snapshotMergeEnabled()
				&& previous != null
				&& gameTime - previous.gameTime() <= 2L
				&& !pose.keySet().containsAll(REQUIRED_POSE_BONES)) {
			Map<String, BonePose> mergedPose = new HashMap<>(previous.bones());
			mergedPose.putAll(pose);
			Set<String> mergedChannels = new HashSet<>(previous.channels());
			mergedChannels.addAll(channels);
			stablePose = mergedPose;
			stableChannels = mergedChannels;
		}
		POSES.put(playerId, new PoseSnapshot(
				Map.copyOf(stablePose), Set.copyOf(stableChannels), gameTime));
	}

	public static void clear() {
		POSES.clear();
		cachedWorld = null;
		renderingPlayerId = -1;
	}

	public static void clearResourceCache() {
		ANIMATION_CHANNELS.clear();
		TRACED_PARTS.clear();
		clear();
	}

	public static void clear(int playerId) {
		POSES.remove(playerId);
	}

	public static boolean isWeaponPoseActive(AbstractClientPlayerEntity player) {
		if (player == null || !player.isAlive()) {
			return false;
		}
		boolean active = TkGun.holdingGun(player)
				|| SoulAnchorSkillClientState.active(player.getId());
		if (!active) {
			POSES.remove(player.getId());
		}
		return active;
	}

	/**
	 * Applies the unified GeckoLib pose stack directly onto the vanilla
	 * {@link PlayerEntityModel} parts and syncs all outer skin overlay layers.
	 */
	public static void applyToModel(AbstractClientPlayerEntity player,
			PlayerEntityModel<?> model) {
		if (player == null || model == null || !player.isAlive()
				|| player.getWorld() == null) {
			return;
		}
		int playerId = player.getId();
		boolean applied = false;

		// Layer 1: Base full-body pose (fixed preview > weapon/anchor > jump backpack / ordinary locomotion)
		if (PlayerLocomotionAnimation.isFixedIdlePreview(playerId)) {
			applied = PlayerLocomotionPoseBridge.applyBasePose(player, model);
		} else if (isWeaponPoseActive(player)) {
			PoseSnapshot snapshot = POSES.get(playerId);
			if (snapshot != null && cachedWorld == player.getWorld()) {
				boolean plainAirLegs = usesPlainAnchorAirLegs(playerId);
				applySnapshotPart(model.body, "torso", snapshot, playerId);
				applySnapshotPart(model.head, "head", snapshot, playerId);
				applySnapshotPart(model.leftArm, "leftArm", snapshot, playerId);
				applySnapshotPart(model.rightArm, "rightArm", snapshot, playerId);
				if (plainAirLegs) {
					PlayerLocomotionPoseBridge.applyLegsOnly(player, model);
				} else {
					applySnapshotPart(model.leftLeg, "leftLeg", snapshot, playerId);
					applySnapshotPart(model.rightLeg, "rightLeg", snapshot, playerId);
				}
				applied = true;
			}
		} else {
			applied = PlayerLocomotionPoseBridge.applyBasePose(player, model);
		}

		// Layer 2: Upper-body non-weapon skill overlay (hunter_spear_deploy / non-gun flag_skill)
		if (PlayerLocomotionPoseBridge.applySkillUpperOverlay(player, model)) {
			applied = true;
		}

		if (applied) {
			model.hat.copyTransform(model.head);
			model.jacket.copyTransform(model.body);
			model.leftSleeve.copyTransform(model.leftArm);
			model.rightSleeve.copyTransform(model.rightArm);
			model.leftPants.copyTransform(model.leftLeg);
			model.rightPants.copyTransform(model.rightLeg);
		}
	}

	private static void applySnapshotPart(ModelPart part, String partName,
			PoseSnapshot snapshot, int playerId) {
		String[] path = pathFor(partName);
		if (path == null) {
			return;
		}
		trace(playerId, snapshot, path, partName);
		applyPathToPart(part, path, snapshot.bones(), snapshot.channels(), true, true);
	}

	static String[] pathFor(String part) {
		return switch (part) {
			case "torso" -> new String[]{"body", "chest"};
			case "head" -> new String[]{"body", "chest", "head"};
			case "leftArm" -> new String[]{"body", "chest", "arm_left"};
			case "rightArm" -> new String[]{"body", "chest", "arm_right"};
			case "leftLeg" -> new String[]{"body", "leg_left"};
			case "rightLeg" -> new String[]{"body", "leg_right"};
			default -> null;
		};
	}

	static void applyPathToPart(ModelPart part, String[] path,
			Map<String, BonePose> bones, Set<String> channels,
			boolean applyPosition, boolean applyRotation) {
		if (applyPosition) {
			Vector3f fallbackPos = new Vector3f(part.pivotX, part.pivotY, part.pivotZ);
			Vector3f pos = transform(path, bones, channels,
					TransformKind.POSITION, fallbackPos);
			part.pivotX = pos.x;
			part.pivotY = pos.y;
			part.pivotZ = pos.z;
		}
		if (applyRotation) {
			Vector3f fallbackRot = new Vector3f(part.pitch, part.yaw, part.roll);
			Vector3f rot = transform(path, bones, channels,
					TransformKind.ROTATION, fallbackRot);
			part.pitch = rot.x;
			part.yaw = rot.y;
			part.roll = rot.z;
		}
	}

	/**
	 * Kinetic Sword already selects its authored jump/fall clips while airborne,
	 * so its leg channels must remain active. Plain non-gun chain poses instead
	 * yield their legs to the normal airborne animation layer.
	 */
	private static boolean usesPlainAnchorAirLegs(int playerId) {
		SoulAnchorSkillClientState.Entry anchor =
				SoulAnchorSkillClientState.get(playerId);
		if (anchor == null || anchor.gunHeld() || anchor.swordSkill()) {
			return false;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		return client.world != null
				&& client.world.getEntityById(playerId)
						instanceof net.minecraft.entity.player.PlayerEntity player
				&& !player.isOnGround();
	}

	static Vector3f transform(String[] path, Map<String, BonePose> bones,
			Set<String> channels, TransformKind type, Vector3f fallback) {
		String directName = path[path.length - 1];
		boolean armPath = directName.equals("arm_left")
				|| directName.equals("arm_right");
		if (armPath && type == TransformKind.POSITION) {
			BonePose arm = bones.get(directName);
			if (arm != null) {
				Matrix4f parent = new Matrix4f();
				for (String parentName : new String[]{"body", "chest"}) {
					BonePose pose = bones.getOrDefault(
							parentName, BonePose.ZERO);
					if (channels.contains(parentName + ".position")) {
						parent.translate(localTranslation(pose));
					}
					Vector3f pivot = pivot(pose);
					parent.translate(pivot);
					if (channels.contains(parentName + ".rotation")) {
						parent.rotate(rotation(pose));
					}
					parent.translate(new Vector3f(pivot).negate());
				}
				Vector3f restPivot = new Vector3f(
						arm.pivotX(), arm.pivotY(), arm.pivotZ());
				Vector3f armOrigin = new Vector3f(
						arm.pivotX() - arm.x(),
						arm.pivotY() + arm.y(),
						arm.pivotZ() + arm.z());
				Vector3f delta = parent.transformPosition(armOrigin)
						.sub(restPivot);
				return new Vector3f(
						fallback.x - delta.x,
						fallback.y - delta.y,
						fallback.z + delta.z);
			}
		}
		if (type == TransformKind.ROTATION) {
			Quaternionf combined = new Quaternionf();
			boolean hasRotation = false;
			for (int i = 0; i < path.length - 1; i++) {
				boolean parentEnabled = !armPath
						|| com.tk.gun.client.LocomotionIsolationDebug
								.armBridgeRotationEnabled(path[i]);
				if (parentEnabled
						&& channels.contains(path[i] + ".rotation")) {
					combined.mul(playerRotation(
							bones.getOrDefault(path[i], BonePose.ZERO)));
					hasRotation = true;
				}
			}
			if (channels.contains(directName + ".rotation")) {
				combined.mul(playerRotation(
						bones.getOrDefault(directName, BonePose.ZERO)));
				hasRotation = true;
			} else {
				combined.mul(rotation(fallback));
			}
			return hasRotation ? eulerZYX(combined.normalize()) : fallback;
		}
		if (type != TransformKind.POSITION) {
			return fallback;
		}

		boolean hasPositionEffect = false;
		Matrix4f transform = new Matrix4f();
		for (int i = 0; i < path.length; i++) {
			String name = path[i];
			BonePose pose = bones.getOrDefault(name, BonePose.ZERO);
			boolean direct = name.equals(directName);
			boolean parentTransformEnabled = !armPath || direct
					|| com.tk.gun.client.LocomotionIsolationDebug
							.armBridgeParentPositionEnabled();
			boolean parentRotationEnabled = direct || !armPath
					|| com.tk.gun.client.LocomotionIsolationDebug
							.armBridgeRotationEnabled(name);
			boolean hasPosition = parentTransformEnabled
					&& channels.contains(name + ".position");
			boolean hasRotation = parentRotationEnabled
					&& channels.contains(name + ".rotation");
			if (hasPosition) {
				transform.translate(localTranslation(pose));
				hasPositionEffect = true;
			}
			Vector3f pivot = pivot(pose);
			transform.translate(pivot);
			if (hasRotation) {
				transform.rotate(rotation(pose));
				hasPositionEffect = true;
			}
			transform.translate(new Vector3f(pivot).negate());
		}
		if (!hasPositionEffect) {
			return fallback;
		}

		// Convert the vanilla model-part pivot into GeckoLib's model basis.
		Vector3f targetPivot = new Vector3f(
				-fallback.x, 24.0F - fallback.y, fallback.z);
		Vector3f movedPivot = transform.transformPosition(
				new Vector3f(targetPivot));
		Vector3f delta = movedPivot.sub(targetPivot);
		return new Vector3f(fallback.x - delta.x,
				fallback.y - delta.y, fallback.z + delta.z);
	}

	private static Vector3f localTranslation(BonePose pose) {
		return new Vector3f(-pose.x(), pose.y(), pose.z());
	}

	private static Vector3f pivot(BonePose pose) {
		return new Vector3f(pose.pivotX(), pose.pivotY(), pose.pivotZ());
	}

	private static Quaternionf rotation(BonePose pose) {
		return new Quaternionf().rotationZYX(
				pose.rotZ(), pose.rotY(), pose.rotX());
	}

	private static Quaternionf playerRotation(BonePose pose) {
		return new Quaternionf().rotationZYX(
				pose.rotZ(), -pose.rotY(), -pose.rotX());
	}

	private static Quaternionf rotation(Vector3f pose) {
		return new Quaternionf().rotationZYX(
				pose.z, pose.y, pose.x);
	}

	private static Vector3f eulerZYX(Quaternionf q) {
		float x = (float) Math.atan2(
				2.0F * (q.w * q.x + q.y * q.z),
				1.0F - 2.0F * (q.x * q.x + q.y * q.y));
		float y = (float) Math.asin(Math.max(-1.0F,
				Math.min(1.0F, 2.0F * (q.w * q.y - q.z * q.x))));
		float z = (float) Math.atan2(
				2.0F * (q.w * q.z + q.x * q.y),
				1.0F - 2.0F * (q.y * q.y + q.z * q.z));
		return new Vector3f(x, y, z);
	}

	private static void trace(int playerId, PoseSnapshot snapshot,
			String[] path, String part) {
		if (!TRACE) {
			return;
		}
		String key = playerId + ":" + part;
		if (!TRACED_PARTS.add(key)) {
			return;
		}
		Set<String> active = new HashSet<>();
		for (String bone : path) {
			for (String channel : Set.of("position", "rotation")) {
				String name = bone + "." + channel;
				if (snapshot.channels().contains(name)) {
					active.add(name);
				}
			}
		}
		TkGun.LOGGER.info("[mechaniciancombat] GeckoLib 姿势写回：player={} part={} channels={}",
				playerId, part, active);
	}

	private static Map<String, Set<String>> channels(Identifier id) {
		return ANIMATION_CHANNELS.computeIfAbsent(id, BowgunPlayerAnimatorPose::parseChannels);
	}

	public static boolean hasChannel(Identifier animationResource,
			String animation, String channel) {
		if (animationResource == null || animation == null || channel == null) {
			return false;
		}
		return channels(animationResource)
				.getOrDefault(animation, Set.of())
				.contains(channel);
	}

	private static Map<String, Set<String>> parseChannels(Identifier id) {
		Map<String, Set<String>> parsed = new HashMap<>();
		try (var resource = MinecraftClient.getInstance().getResourceManager()
				.getResource(id).orElseThrow().getInputStream();
			 var reader = new InputStreamReader(resource, StandardCharsets.UTF_8)) {
			JsonObject animations = JsonParser.parseReader(reader)
					.getAsJsonObject().getAsJsonObject("animations");
			for (Map.Entry<String, JsonElement> animation : animations.entrySet()) {
				Set<String> keys = new HashSet<>();
				JsonObject bones = animation.getValue().getAsJsonObject()
						.getAsJsonObject("bones");
				if (bones != null) {
					for (Map.Entry<String, JsonElement> bone : bones.entrySet()) {
						JsonObject boneChannels = bone.getValue().getAsJsonObject();
						for (String channel : Set.of("position", "rotation")) {
							if (boneChannels.has(channel)) {
								keys.add(bone.getKey() + "." + channel);
							}
						}
					}
				}
				parsed.put(animation.getKey(), Set.copyOf(keys));
			}
		} catch (Exception exception) {
			TkGun.LOGGER.error("[mechaniciancombat] 读取 GeckoLib 姿势通道失败：{}",
					id, exception);
		}
		return Map.copyOf(parsed);
	}

	public record BonePose(float x, float y, float z,
			float rotX, float rotY, float rotZ,
			float pivotX, float pivotY, float pivotZ) {
		private static final BonePose ZERO =
				new BonePose(0, 0, 0, 0, 0, 0, 0, 0, 0);
	}

	private record PoseSnapshot(Map<String, BonePose> bones,
			Set<String> channels, long gameTime) {
	}
}
