package com.tk.gun.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tk.gun.TkGun;
import com.tk.gun.block.ArmorDressingStationBlockEntity;
import com.tk.gun.item.MechanicianUndersuitItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Samples the player's authored helmet clips on the active station head. */
final class ArmorStationHelmetPose {
	private static final Identifier RESOURCE =
			TkGun.id("armor_models/helmet.bbmodel");
	private static final Map<String, String> BONE_MAP = Map.of(
			"头2", "头",
			"A2", "A",
			"C2", "C",
			"mask2", "mask",
			"mask_3", "mask_2");
	private static Map<String, Map<String, BoneClip>> clips;

	static void clearCache() {
		clips = null;
	}

	static void apply(ArmorDressingStationBlockEntity station, GeoBone bone,
			float partialTick) {
		String sourceBone = BONE_MAP.get(bone.getName());
		if (sourceBone == null
				|| station.phase()
						!= ArmorDressingStationBlockEntity.Phase.ACTIVE) {
			return;
		}
		AbstractClientPlayerEntity player =
				ArmorDressingClientState.playerAt(station.getPos());
		if (player == null
				|| !station.getPos().equals(
						ArmorDressingClientState.mountedStationPos(
								player.getId()))
				|| !MechanicianUndersuitItem.isWearingOuterSet(player)) {
			return;
		}
		HelmetClientState.Pose pose = HelmetClientState.pose(player);
		BoneClip clip = clips().getOrDefault(pose.animation(), Map.of())
				.get(sourceBone);
		if (clip == null) {
			return;
		}
		BoneSnapshot initial = bone.getInitialSnapshot();
		float initialX = initial == null ? bone.getRotX()
				: initial.getRotX();
		float initialY = initial == null ? bone.getRotY()
				: initial.getRotY();
		float initialZ = initial == null ? bone.getRotZ()
				: initial.getRotZ();
		float offsetX = initial == null ? bone.getPosX()
				: initial.getOffsetX();
		float offsetY = initial == null ? bone.getPosY()
				: initial.getOffsetY();
		float offsetZ = initial == null ? bone.getPosZ()
				: initial.getOffsetZ();
		float scaleX = initial == null ? bone.getScaleX()
				: initial.getScaleX();
		float scaleY = initial == null ? bone.getScaleY()
				: initial.getScaleY();
		float scaleZ = initial == null ? bone.getScaleZ()
				: initial.getScaleZ();
		float seconds = MathHelper.clamp(pose.seconds(), 0.0F, 0.75F);
		double[] rotation = sample(clip.rotation, seconds, 0.0D, 0.0D, 0.0D);
		double[] position = sample(clip.position, seconds, 0.0D, 0.0D, 0.0D);
		double[] scale = sample(clip.scale, seconds, 1.0D, 1.0D, 1.0D);

		// Blockbench X/Y rotation and X translation need the same axis
		// conversion used when the station's own animations are exported.
		bone.updateRotation(
				initialX - (float) Math.toRadians(rotation[0]),
				initialY - (float) Math.toRadians(rotation[1]),
				initialZ + (float) Math.toRadians(rotation[2]));
		bone.updatePosition(
				offsetX - (float) position[0],
				offsetY + (float) position[1],
				offsetZ + (float) position[2]);
		bone.updateScale(
				scaleX * (float) scale[0],
				scaleY * (float) scale[1],
				scaleZ * (float) scale[2]);
	}

	private static Map<String, Map<String, BoneClip>> clips() {
		if (clips != null) {
			return clips;
		}
		Map<String, Map<String, BoneClip>> loaded = new HashMap<>();
		MinecraftClient client = MinecraftClient.getInstance();
		try (var stream = client.getResourceManager()
				.getResourceOrThrow(RESOURCE).getInputStream();
			 var reader = new InputStreamReader(stream,
					 StandardCharsets.UTF_8)) {
			JsonObject document = JsonParser.parseReader(reader)
					.getAsJsonObject();
			for (JsonElement animationValue :
					document.getAsJsonArray("animations")) {
				JsonObject animation = animationValue.getAsJsonObject();
				String animationName = animation.get("name").getAsString();
				if (!"收起".equals(animationName)
						&& !"展开".equals(animationName)) {
					continue;
				}
				Map<String, BoneClip> bones = new HashMap<>();
				for (JsonElement animatorValue : animation
						.getAsJsonObject("animators").asMap().values()) {
					JsonObject animator =
							animatorValue.getAsJsonObject();
					String boneName = animator.get("name").getAsString();
					JsonArray keyframes =
							animator.getAsJsonArray("keyframes");
					bones.put(boneName, new BoneClip(
							compileTrack(keyframes, "rotation"),
							compileTrack(keyframes, "position"),
							compileTrack(keyframes, "scale")));
				}
				loaded.put(animationName, Map.copyOf(bones));
			}
		} catch (Exception exception) {
			TkGun.LOGGER.error(
					"[mechaniciancombat] Unable to load station helmet pose {}",
					RESOURCE, exception);
		}
		clips = Map.copyOf(loaded);
		return clips;
	}

	private static List<Keyframe> compileTrack(JsonArray keyframes,
			String channel) {
		List<Keyframe> result = new ArrayList<>();
		for (JsonElement value : keyframes) {
			JsonObject keyframe = value.getAsJsonObject();
			if (!channel.equals(keyframe.get("channel").getAsString())
					|| !keyframe.has("data_points")) {
				continue;
			}
			JsonArray points = keyframe.getAsJsonArray("data_points");
			if (points.isEmpty()) {
				continue;
			}
			JsonObject point = points.get(0).getAsJsonObject();
			result.add(new Keyframe(
					keyframe.get("time").getAsFloat(),
					point.get("x").getAsDouble(),
					point.get("y").getAsDouble(),
					point.get("z").getAsDouble()));
		}
		result.sort(Comparator.comparingDouble(Keyframe::time));
		return List.copyOf(result);
	}

	private static double[] sample(List<Keyframe> frames, double time,
			double fallbackX, double fallbackY, double fallbackZ) {
		if (frames.isEmpty()) {
			return new double[]{fallbackX, fallbackY, fallbackZ};
		}
		Keyframe first = frames.get(0);
		if (time <= first.time) {
			return first.values();
		}
		Keyframe last = frames.get(frames.size() - 1);
		if (time >= last.time) {
			return last.values();
		}
		for (int index = 1; index < frames.size(); index++) {
			Keyframe right = frames.get(index);
			if (time > right.time) {
				continue;
			}
			Keyframe left = frames.get(index - 1);
			double span = right.time - left.time;
			double amount = span <= 1.0E-7D
					? 1.0D : (time - left.time) / span;
			return new double[]{
					lerp(left.x, right.x, amount),
					lerp(left.y, right.y, amount),
					lerp(left.z, right.z, amount)
			};
		}
		return last.values();
	}

	private static double lerp(double from, double to, double amount) {
		return from + (to - from) * amount;
	}

	private record BoneClip(List<Keyframe> rotation,
			List<Keyframe> position, List<Keyframe> scale) {
	}

	private record Keyframe(float time, double x, double y, double z) {
		private double[] values() {
			return new double[]{x, y, z};
		}
	}

	private ArmorStationHelmetPose() {
	}
}
