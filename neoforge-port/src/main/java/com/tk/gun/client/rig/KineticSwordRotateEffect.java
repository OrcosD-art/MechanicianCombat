package com.tk.gun.client.rig;

import com.tk.gun.TkGun;
import com.tk.gun.client.GunClientState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.cache.object.GeoBone;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Live-clock sampling for the Kinetic Sword rotate effect planes.
 *
 * <p>Driven directly from the active GeckoLib controller's {@code integratedTick}
 * so hitstop freezes ({@code 0.0x}) and follow-through snaps ({@code 1.15x})
 * stay locked 1:1 with the sword geometry, while strict per-frame mutual
 * exclusion guarantees at most one {@code ATK_*} plane is visible per frame.</p>
 */
public final class KineticSwordRotateEffect {
	private static final Identifier ANIMATION =
			TkGun.id("animations/entity/kinetic_sword_rig.animation.json");
	private static final Map<String, ClipData> CACHE = new HashMap<>();
	private static final Vec3 ZERO = new Vec3(0.0F, 0.0F, 0.0F);
	private static final Vec3 ONE = new Vec3(1.0F, 1.0F, 1.0F);

	public static boolean isEffectBone(String name) {
		return name != null && ("EFFECT".equals(name)
				|| name.matches("ATK_[1-8](-2)?"));
	}

	private static boolean isSlashClipActive(GunClientState.Entry entry,
			String animation) {
		if (entry == null || animation == null) {
			return false;
		}
		if (entry.state == TkGun.State.MELEE && !entry.meleeReturning) {
			return true;
		}
		return entry.state == TkGun.State.ROLL
				&& "idle_to_run".equals(animation);
	}

	/**
	 * True across the entire continuous active slash span (from first {@code ATK_*}
	 * onset to last {@code ATK_*} end) so {@link KineticSwordEnergyEffect} stays
	 * suppressed during inter-slash gaps and hitstop boundaries.
	 */
	public static boolean isInActiveSlashSpan(Entity entity, String animation,
			double animationSeconds) {
		GunClientState.Entry entry = entity == null ? null
				: GunClientState.get(entity.getId());
		if (!isSlashClipActive(entry, animation)) {
			return false;
		}
		ClipData clip = load().get(animation);
		if (clip == null || !clip.hasSlashSpan()) {
			return false;
		}
		double seconds = Math.max(0.0D, animationSeconds);
		return seconds >= clip.firstAtkStart() - 1.0E-4D
				&& seconds <= clip.lastAtkEnd() + 1.0E-4D;
	}

	public static void apply(GeoBone bone, Entity entity, String animation,
			double animationSeconds) {
		if (!isEffectBone(bone.getName())) {
			return;
		}
		GunClientState.Entry entry = entity == null ? null
				: GunClientState.get(entity.getId());
		if (!isSlashClipActive(entry, animation)) {
			hide(bone);
			return;
		}
		ClipData clip = load().get(animation);
		if (clip == null) {
			hide(bone);
			return;
		}
		double seconds = Math.max(0.0D, animationSeconds);
		String boneName = bone.getName();
		if (!"EFFECT".equals(boneName)) {
			String activeBone = resolveActiveStepBone(clip, seconds);
			if (!boneName.equals(activeBone)) {
				hide(bone);
				return;
			}
		}
		BoneChannels channels = clip.bones().get(boneName);
		Vec3 rotation = sample(channels == null ? null
				: channels.rotation(), seconds);
		if (rotation != null) {
			bone.setRotX((float) Math.toRadians(rotation.x()));
			bone.setRotY((float) Math.toRadians(rotation.y()));
			bone.setRotZ((float) Math.toRadians(rotation.z()));
		}
		Vec3 position = sample(channels == null ? null
				: channels.position(), seconds);
		if (position != null) {
			bone.setPosX(position.x());
			bone.setPosY(position.y());
			bone.setPosZ(position.z());
		}
		Vec3 scale = sample(channels == null ? null
				: channels.scale(), seconds);
		setScale(bone, scale == null
				? ("EFFECT".equals(boneName) ? ONE : ZERO)
				: scale);
	}

	/** Strict single-bone mutual exclusion: selects at most one visible ATK_* bone. */
	private static String resolveActiveStepBone(ClipData clip, double seconds) {
		for (String bone : clip.stepBones()) {
			BoneChannels channels = clip.bones().get(bone);
			Vec3 scale = sample(channels == null ? null
					: channels.scale(), seconds);
			if (isNonZeroScale(scale)) {
				return bone;
			}
		}
		return null;
	}

	private static boolean isNonZeroScale(Vec3 scale) {
		return scale != null
				&& Math.abs(scale.x()) > 1.0E-4F
				&& Math.abs(scale.y()) > 1.0E-4F
				&& Math.abs(scale.z()) > 1.0E-4F;
	}

	private static void setScale(GeoBone bone, Vec3 scale) {
		bone.setScaleX(scale.x());
		bone.setScaleY(scale.y());
		bone.setScaleZ(scale.z());
	}

	private static void hide(GeoBone bone) {
		setScale(bone, ZERO);
	}

	public static void clearCache() {
		CACHE.clear();
	}

	private static Map<String, ClipData> load() {
		if (!CACHE.isEmpty()) {
			return CACHE;
		}
		try (var stream = MinecraftClient.getInstance().getResourceManager()
				.getResource(ANIMATION).orElseThrow().getInputStream();
			 var reader = new InputStreamReader(stream,
					 StandardCharsets.UTF_8)) {
			var animations = com.google.gson.JsonParser.parseReader(reader)
					.getAsJsonObject().getAsJsonObject("animations");
			for (String animationName : animations.keySet()) {
				var animation = animations.getAsJsonObject(animationName);
				if (animation == null || !animation.has("bones")) {
					continue;
				}
				double clipLength = animation.has("animation_length")
						? animation.get("animation_length").getAsDouble()
						: 1.0D;
				var bones = animation.getAsJsonObject("bones");
				Map<String, BoneChannels> parsed = new HashMap<>();
				List<String> stepBones = new ArrayList<>();
				double firstStart = Double.POSITIVE_INFINITY;
				double lastEnd = Double.NEGATIVE_INFINITY;
				for (String boneName : bones.keySet()) {
					if (!isEffectBone(boneName)) {
						continue;
					}
					var bone = bones.getAsJsonObject(boneName);
					TreeMap<Double, Vec3> scaleMap = channel(bone.get("scale"));
					parsed.put(boneName, new BoneChannels(
							channel(bone.get("rotation")),
							channel(bone.get("position")),
							scaleMap));
					if (boneName.startsWith("ATK_")) {
						stepBones.add(boneName);
						if (scaleMap != null) {
							boolean active = false;
							for (var entry : scaleMap.entrySet()) {
								boolean vis = isNonZeroScale(entry.getValue());
								if (vis && !active) {
									firstStart = Math.min(firstStart, entry.getKey());
									active = true;
								} else if (!vis && active) {
									lastEnd = Math.max(lastEnd, entry.getKey());
									active = false;
								}
							}
							if (active) {
								lastEnd = Math.max(lastEnd, clipLength);
							}
						}
					}
				}
				stepBones.sort(Comparator.naturalOrder());
				CACHE.put(animationName, new ClipData(
						Map.copyOf(parsed),
						List.copyOf(stepBones),
						firstStart, lastEnd));
			}
		} catch (Exception exception) {
			TkGun.LOGGER.error(
					"[mechaniciancombat] Failed to load Kinetic Sword rotate effect",
					exception);
		}
		return CACHE;
	}

	private static TreeMap<Double, Vec3> channel(
			com.google.gson.JsonElement source) {
		if (source == null) {
			return null;
		}
		TreeMap<Double, Vec3> frames = new TreeMap<>();
		if (source.isJsonArray()) {
			Vec3 constant = vector(source);
			if (constant != null) {
				frames.put(0.0D, constant);
				return frames;
			}
			return null;
		}
		if (!source.isJsonObject()) {
			return null;
		}
		var framesObject = source.getAsJsonObject();
		if (framesObject.has("vector")) {
			Vec3 constant = vector(framesObject.get("vector"));
			if (constant != null) {
				frames.put(0.0D, constant);
				return frames;
			}
			return null;
		}
		for (var frame : framesObject.entrySet()) {
			var value = frame.getValue();
			Vec3 vector = vectorValue(value);
			if (vector != null) {
				frames.put(Double.parseDouble(frame.getKey()), vector);
			}
		}
		return frames.isEmpty() ? null : frames;
	}

	private static Vec3 vectorValue(
			com.google.gson.JsonElement value) {
		if (value == null || !value.isJsonObject()) {
			return vector(value);
		}
		var object = value.getAsJsonObject();
		if (object.has("vector")) {
			return vector(object.get("vector"));
		}
		return object.has("post")
				? vectorValue(object.get("post")) : null;
	}

	private static Vec3 vector(com.google.gson.JsonElement value) {
		if (value == null || !value.isJsonArray()
				|| value.getAsJsonArray().size() != 3) {
			return null;
		}
		return new Vec3(value.getAsJsonArray().get(0).getAsFloat(),
				value.getAsJsonArray().get(1).getAsFloat(),
				value.getAsJsonArray().get(2).getAsFloat());
	}

	private static Vec3 sample(TreeMap<Double, Vec3> frames, double seconds) {
		if (frames == null || frames.isEmpty()) {
			return null;
		}
		var frame = frames.floorEntry(seconds);
		return frame == null ? frames.firstEntry().getValue()
				: frame.getValue();
	}

	private record ClipData(Map<String, BoneChannels> bones,
			List<String> stepBones,
			double firstAtkStart, double lastAtkEnd) {
		private boolean hasSlashSpan() {
			return Double.isFinite(firstAtkStart)
					&& Double.isFinite(lastAtkEnd)
					&& lastAtkEnd > firstAtkStart;
		}
	}

	private record BoneChannels(TreeMap<Double, Vec3> rotation,
			TreeMap<Double, Vec3> position,
			TreeMap<Double, Vec3> scale) {
	}

	private record Vec3(float x, float y, float z) {
	}

	private KineticSwordRotateEffect() {
	}
}
