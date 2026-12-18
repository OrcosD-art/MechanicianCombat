package com.tk.gun.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tk.gun.TkGun;
import com.tk.gun.item.CombatBackpackAnimation;
import com.tk.gun.item.ProfessionBackpackVisual;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Small deterministic sampler for the jump backpack's hand-drawn states.
 *
 * <p>The accessory renderer is invoked manually by several rendering layers.
 * Driving these bones directly avoids depending on the item animation manager's
 * tick ownership, which is not stable when the same accessory renderer is used
 * for the local and remote players.</p>
 */
public final class CombatBackpackPoseAnimation {
	private static final Map<Identifier, Map<String, Clip>> CLIPS_BY_VARIANT =
			new HashMap<>();

	public static void clearCache() {
		CLIPS_BY_VARIANT.clear();
	}

	public static String clipName(CombatBackpackAnimation.Phase phase) {
		return clipName(phase, false);
	}

	public static String clipName(CombatBackpackAnimation.Phase phase,
			boolean jumpThruster) {
		if (jumpThruster) {
			return switch (phase) {
				case READY_TO_FLY, FLYING -> "jump_fly";
				case CLOSE, CD, READY -> "jump_cd";
				case MAINTENANCE -> "Maintenance";
				case MISSILE_AIM -> "misslie_aim";
				case MISSILE_CD -> "misslie_CD";
				default -> "jump_cd";
			};
		}
		return switch (phase) {
			case AIM -> "aim";
			case CD -> "CD";
			case READY -> "ready";
			case MAINTENANCE -> "Maintenance";
			case READY_TO_FLY, FLYING -> "jump_fly";
			case CLOSE -> "jump_cd";
			case MISSILE_AIM -> "misslie_aim";
			case MISSILE_CD -> "misslie_CD";
			// The replacement War Banner backpack is a static model with no
			// open/close or active backpack animation.
			case BANNER_READY, BANNER_AIM, BANNER_CD -> null;
			default -> null;
		};
	}

	public static void apply(GeoBone bone,
			ProfessionBackpackVisual.AssetSpec spec,
			CombatBackpackAnimation.Phase phase,
			double seconds, boolean jumpThruster) {
		BoneSnapshot initial = bone.getInitialSnapshot();
		if (initial != null) {
			bone.setPosX(initial.getOffsetX());
			bone.setPosY(initial.getOffsetY());
			bone.setPosZ(initial.getOffsetZ());
			bone.setRotX(initial.getRotX());
			bone.setRotY(initial.getRotY());
			bone.setRotZ(initial.getRotZ());
			bone.setScaleX(initial.getScaleX());
			bone.setScaleY(initial.getScaleY());
			bone.setScaleZ(initial.getScaleZ());
		}

		if (spec == null || spec.staticModel()) {
			return;
		}
		String name = clipName(phase, jumpThruster);
		if (name == null) {
			return;
		}
		Clip clip = clipsFor(spec).get(name);
		BoneChannels channels = clip == null ? null : clip.bones().get(bone.getName());
		if (channels == null) {
			return;
		}
		Vec3 rotation = sample(channels.rotation(), seconds);
		Vec3 position = sample(channels.position(), seconds);
		Vec3 scale = sample(channels.scale(), seconds);
		// Standard Bedrock/GeckoLib convention across all backpack clips:
		// negate X/Y rotation into GeckoLib radians (keep Z); keep position X
		// un-negated because RenderUtil.translateMatrixToBone applies -posX/16.
		if (rotation != null) {
			float baseX = initial == null ? 0.0F : initial.getRotX();
			float baseY = initial == null ? 0.0F : initial.getRotY();
			float baseZ = initial == null ? 0.0F : initial.getRotZ();
			bone.setRotX(baseX - (float) Math.toRadians(rotation.x()));
			bone.setRotY(baseY - (float) Math.toRadians(rotation.y()));
			bone.setRotZ(baseZ + (float) Math.toRadians(rotation.z()));
		}
		if (position != null) {
			bone.setPosX(position.x());
			bone.setPosY(position.y());
			bone.setPosZ(position.z());
		}
		if (scale != null) {
			bone.setScaleX(scale.x());
			bone.setScaleY(scale.y());
			bone.setScaleZ(scale.z());
		}
	}

	/** Applies missile-bay motion on top of the backpack's current base pose. */
	public static void applyMissileOverlay(GeoBone bone,
			ProfessionBackpackVisual.AssetSpec spec,
			CombatBackpackAnimation.Phase phase, double seconds) {
		if (spec == null || spec.staticModel()) {
			return;
		}
		if (phase != CombatBackpackAnimation.Phase.MISSILE_AIM
				&& phase != CombatBackpackAnimation.Phase.MISSILE_CD) {
			return;
		}
		if (!"missile_left".equals(bone.getName())
				&& !"missile_right".equals(bone.getName())) {
			return;
		}
		Clip clip = clipsFor(spec).get(clipName(phase));
		BoneChannels channels =
				clip == null ? null : clip.bones().get(bone.getName());
		if (channels == null) {
			return;
		}
		BoneSnapshot initial = bone.getInitialSnapshot();
		Vec3 rotation = sample(channels.rotation(), seconds);
		Vec3 position = sample(channels.position(), seconds);
		Vec3 scale = sample(channels.scale(), seconds);
		if (rotation != null) {
			float baseX = initial == null ? 0.0F : initial.getRotX();
			float baseY = initial == null ? 0.0F : initial.getRotY();
			float baseZ = initial == null ? 0.0F : initial.getRotZ();
			bone.setRotX(baseX - (float) Math.toRadians(rotation.x()));
			bone.setRotY(baseY - (float) Math.toRadians(rotation.y()));
			bone.setRotZ(baseZ + (float) Math.toRadians(rotation.z()));
		}
		if (position != null) {
			bone.setPosX(position.x());
			bone.setPosY(position.y());
			bone.setPosZ(position.z());
		}
		if (scale != null) {
			bone.setScaleX(scale.x());
			bone.setScaleY(scale.y());
			bone.setScaleZ(scale.z());
		}
	}

	private static Map<String, Clip> clipsFor(
			ProfessionBackpackVisual.AssetSpec spec) {
		Map<String, Clip> cached = CLIPS_BY_VARIANT.get(spec.variantKey());
		if (cached != null) {
			return cached;
		}
		Map<String, Clip> loaded = new HashMap<>();
		MinecraftClient client = MinecraftClient.getInstance();
		try {
			loadClips(client, loaded, spec.animationLocation());
			for (Identifier extra : spec.extraAnimationLocations()) {
				loadClips(client, loaded, extra);
			}
		} catch (Exception exception) {
			TkGun.LOGGER.error(
					"[mechaniciancombat] Failed to load backpack state animation {} for variant {}",
					spec.animationLocation(), spec.variantKey(), exception);
		}
		Map<String, Clip> frozen = Map.copyOf(loaded);
		CLIPS_BY_VARIANT.put(spec.variantKey(), frozen);
		return frozen;
	}

	private static void loadClips(MinecraftClient client, Map<String, Clip> loaded,
			Identifier resourceId) throws Exception {
		var resource = client.getResourceManager().getResource(resourceId)
				.orElseThrow();
		try (var stream = resource.getInputStream();
			 var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
			JsonObject animations = JsonParser.parseReader(reader)
					.getAsJsonObject().getAsJsonObject("animations");
			for (Map.Entry<String, JsonElement> animation : animations.entrySet()) {
				JsonObject bones = animation.getValue().getAsJsonObject()
						.getAsJsonObject("bones");
				Map<String, BoneChannels> parsed = new HashMap<>();
				if (bones != null) {
					for (Map.Entry<String, JsonElement> bone : bones.entrySet()) {
						JsonObject channels = bone.getValue().getAsJsonObject();
						parsed.put(bone.getKey(), new BoneChannels(
								channel(channels, "rotation"),
								channel(channels, "position"),
								channel(channels, "scale")));
					}
				}
				loaded.put(animation.getKey(), new Clip(Map.copyOf(parsed)));
			}
		}
	}

	private static TreeMap<Double, Vec3> channel(JsonObject bone, String name) {
		JsonElement source = bone.get(name);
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
		JsonObject sourceObject = source.getAsJsonObject();
		if (sourceObject.has("vector")) {
			Vec3 constant = vector(sourceObject.get("vector"));
			if (constant != null) {
				frames.put(0.0D, constant);
			}
			return frames.isEmpty() ? null : frames;
		}
		for (Map.Entry<String, JsonElement> frame : sourceObject.entrySet()) {
			JsonElement value = frame.getValue().isJsonObject()
					? frame.getValue().getAsJsonObject().get("vector")
					: frame.getValue();
			Vec3 vector = vector(value);
			if (vector == null) {
				continue;
			}
			frames.put(Double.parseDouble(frame.getKey()), vector);
		}
		return frames.isEmpty() ? null : frames;
	}

	private static Vec3 vector(JsonElement value) {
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
		Map.Entry<Double, Vec3> first = frames.firstEntry();
		Map.Entry<Double, Vec3> last = frames.lastEntry();
		if (seconds <= first.getKey()) {
			return first.getValue();
		}
		if (seconds >= last.getKey()) {
			return last.getValue();
		}
		Map.Entry<Double, Vec3> before = frames.floorEntry(seconds);
		Map.Entry<Double, Vec3> after = frames.ceilingEntry(seconds);
		if (before == null || after == null) {
			return after == null ? before.getValue() : after.getValue();
		}
		double span = after.getKey() - before.getKey();
		if (span <= 1.0E-8D) {
			return after.getValue();
		}
		float t = (float) ((seconds - before.getKey()) / span);
		Vec3 a = before.getValue();
		Vec3 b = after.getValue();
		return new Vec3(a.x() + (b.x() - a.x()) * t,
				a.y() + (b.y() - a.y()) * t,
				a.z() + (b.z() - a.z()) * t);
	}

	private record Clip(Map<String, BoneChannels> bones) {
	}

	private record BoneChannels(TreeMap<Double, Vec3> rotation,
			TreeMap<Double, Vec3> position,
			TreeMap<Double, Vec3> scale) {
	}

	private record Vec3(float x, float y, float z) {
	}

	private CombatBackpackPoseAnimation() {
	}
}
