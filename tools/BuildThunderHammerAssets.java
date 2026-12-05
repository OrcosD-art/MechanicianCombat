import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Converts the authored Thunder Hammer bbmodel without relying on the broken
 * headless GeckoLib export path.
 */
public final class BuildThunderHammerAssets {
	private static final Gson GSON = new GsonBuilder()
			.disableHtmlEscaping().create();
	private static final Path ROOT = Path.of(
			"D:/codex/mod/rebuild");
	private static final Path SOURCE = Path.of(
			"D:/Download/USER/work/AModel/机械师装备/锤");
	private static final Path PROJECT = SOURCE.resolve("战锤.bbmodel");
	private static final Path ITEM_SOURCE =
			SOURCE.resolve("战锤物品 - Converted.json");
	private static final Path MAIN_TEXTURE = SOURCE.resolve("战锤.png");
	private static final Path EFFECT_TEXTURE =
			SOURCE.resolve("sword_effect_3_d.png");
	private static final Path REFERENCE_GEO = ROOT.resolve(
			"mod/src/main/resources/assets/mechaniciancombat/"
					+ "geo/entity/kinetic_sword_rig.geo.json");
	private static final Path OUTPUT =
			ROOT.resolve("work/thunder_hammer_generated");
	private static final List<Path> RESOURCE_ROOTS = List.of(
			ROOT.resolve("mod/src/main/resources"),
			ROOT.resolve("neoforge-port/src/main/resources"));

	private static final int TEXTURE_WIDTH = 48;
	private static final int TEXTURE_HEIGHT = 48;
	private static final String IDENTIFIER =
			"geometry.mechaniciancombat.thunder_hammer_rig";
	private static final Set<String> BODY_BONES = Set.of(
			"body", "chest", "head", "arm_left", "arm_right",
			"leg_left", "leg_right");
	private static final Set<String> WEAPON_GROUPS = Set.of(
			"body", "chest", "Great_hammer", "rotate_effect",
			"effect_step_1", "effect_step_2", "effect_step_3",
			"effect_step_4", "effect_step_5", "bone", "bone2", "bone3",
			"head", "arm_left", "arm_right", "leg_right", "leg_left");

	private static final Map<String, JsonObject> ELEMENTS =
			new HashMap<>();
	private static final Map<String, JsonObject> GROUPS =
			new HashMap<>();
	private static final Map<String, JsonObject> PLAYER_BONES =
			new HashMap<>();
	private static final List<JsonObject> BONES = new ArrayList<>();
	private static final Set<String> VISITED = new HashSet<>();

	public static void main(String[] args) throws Exception {
		JsonObject project = read(PROJECT);
		for (JsonElement element : project.getAsJsonArray("elements")) {
			JsonObject cube = element.getAsJsonObject();
			ELEMENTS.put(cube.get("uuid").getAsString(), cube);
		}
		if (project.has("groups")) {
			for (JsonElement element : project.getAsJsonArray("groups")) {
				JsonObject group = element.getAsJsonObject();
				GROUPS.put(group.get("uuid").getAsString(), group);
			}
		}
		JsonObject reference = read(REFERENCE_GEO);
		for (JsonElement element : reference
				.getAsJsonArray("minecraft:geometry").get(0)
				.getAsJsonObject().getAsJsonArray("bones")) {
			JsonObject bone = element.getAsJsonObject();
			String name = bone.get("name").getAsString();
			if (BODY_BONES.contains(name)) {
				PLAYER_BONES.put(name, bone.deepCopy());
			}
		}
		for (JsonElement root : project.getAsJsonArray("outliner")) {
			if (root.isJsonObject()) {
				addGroup(root.getAsJsonObject(), null);
			}
		}
		Set<String> required = new HashSet<>(WEAPON_GROUPS);
		required.add("effects");
		required.add("EFFECT_1");
		required.add("EFFECT_2");
		required.removeAll(VISITED);
		if (!required.isEmpty()) {
			throw new IllegalStateException("Missing bones " + required);
		}

		JsonObject geometry = buildGeometry();
		JsonObject animation = buildAnimations(project);
		JsonObject item = buildItem();

		Files.createDirectories(OUTPUT);
		Path geo = OUTPUT.resolve(
				"thunder_hammer_rig.geo.json");
		Path anim = OUTPUT.resolve(
				"thunder_hammer_rig.animation.json");
		Path itemPath = OUTPUT.resolve(
				"thunder_hammer.item.json");
		write(geo, geometry);
		write(anim, animation);
		write(itemPath, item);
		deploy(geo, anim);

		System.out.println("Thunder Hammer: bones=" + BONES.size()
				+ " animations=" + animation.getAsJsonObject("animations")
						.size()
				+ " texture=" + TEXTURE_WIDTH + "x" + TEXTURE_HEIGHT);
	}

	private static void addGroup(JsonObject group, String parent) {
		JsonObject definition = group;
		if (!group.has("name") && group.has("uuid")) {
			definition = GROUPS.get(group.get("uuid").getAsString());
		}
		if (definition == null) {
			return;
		}
		String name = definition.get("name").getAsString();
		if (!WEAPON_GROUPS.contains(name)) {
			return;
		}
		VISITED.add(name);
		if (PLAYER_BONES.containsKey(name)) {
			BONES.add(PLAYER_BONES.get(name).deepCopy());
		} else {
			JsonObject bone = new JsonObject();
			bone.addProperty("name", name);
			if (parent != null) {
				bone.addProperty("parent", parent);
			}
			bone.add("pivot", mirroredPoint(
					definition.getAsJsonArray("origin")));
			JsonArray rotation = mirroredRotation(
					definition.getAsJsonArray("rotation"));
			if (rotation != null) {
				bone.add("rotation", rotation);
			}
			JsonArray cubes = new JsonArray();
			for (JsonElement child : children(group)) {
				if (child.isJsonPrimitive()) {
					JsonObject element = ELEMENTS.get(child.getAsString());
					if (element == null) {
						continue;
					}
					if ("locator".equals(optional(
							element, "type", ""))) {
						addLocator(element, name);
						continue;
					}
					if (!"cube".equals(optional(element, "type", ""))) {
						continue;
					}
					JsonObject cube = convertCube(element);
					if (cube.has("uv")) {
						cubes.add(cube);
					}
					continue;
				}
				JsonObject childObject = child.getAsJsonObject();
				if ("locator".equals(optional(
						childObject, "type", ""))) {
					addLocator(childObject, name);
				}
			}
			if (!cubes.isEmpty()) {
				bone.add("cubes", cubes);
			}
			BONES.add(bone);
		}
		for (JsonElement child : children(group)) {
			if (child.isJsonObject()) {
				addGroup(child.getAsJsonObject(), name);
			}
		}
	}

	private static void addLocator(JsonObject element, String parent) {
		String name = optional(element, "name", "");
		if (!Set.of("effects", "EFFECT_1", "EFFECT_2").contains(name)) {
			return;
		}
		VISITED.add(name);
		JsonObject locator = new JsonObject();
		locator.addProperty("name", name);
		locator.addProperty("parent", parent);
		locator.add("pivot", mirroredPoint(
				element.getAsJsonArray("position")));
		BONES.add(locator);
	}

	private static List<JsonElement> children(JsonObject group) {
		JsonElement source = group.get("children");
		if (source == null || source.isJsonNull()) {
			return List.of();
		}
		List<JsonElement> result = new ArrayList<>();
		if (source.isJsonArray()) {
			for (JsonElement child : source.getAsJsonArray()) {
				if (child.isJsonPrimitive()) {
					for (String token : child.getAsString().trim()
							.split("\\s+")) {
						if (!token.isBlank()) {
							result.add(new com.google.gson.JsonPrimitive(
									token));
						}
					}
				} else {
					result.add(child);
				}
			}
			return result;
		}
		if (source.isJsonPrimitive()) {
			for (String token : source.getAsString().trim()
					.split("\\s+")) {
				if (!token.isBlank()) {
					result.add(new com.google.gson.JsonPrimitive(token));
				}
			}
			return result;
		}
		result.add(source);
		return result;
	}

	private static JsonObject convertCube(JsonObject element) {
		JsonObject cube = new JsonObject();
		JsonArray from = element.getAsJsonArray("from");
		JsonArray to = element.getAsJsonArray("to");
		cube.add("origin", array(
				-number(to, 0), number(from, 1), number(from, 2)));
		cube.add("size", array(
				Math.abs(number(to, 0) - number(from, 0)),
				Math.abs(number(to, 1) - number(from, 1)),
				Math.abs(number(to, 2) - number(from, 2))));
		if (element.has("origin")) {
			cube.add("pivot", mirroredPoint(
					element.getAsJsonArray("origin")));
		}
		JsonArray rotation = mirroredRotation(
				element.getAsJsonArray("rotation"));
		if (rotation != null) {
			cube.add("rotation", rotation);
		}
		JsonObject uv = new JsonObject();
		for (var faceEntry : element.getAsJsonObject("faces")
				.entrySet()) {
			JsonObject face = faceEntry.getValue().getAsJsonObject();
			JsonElement texture = face.get("texture");
			if (texture == null || texture.isJsonNull()
					|| (texture.getAsInt() != 0
							&& texture.getAsInt() != 1)) {
				continue;
			}
			JsonArray sourceUv = face.getAsJsonArray("uv");
			double x1 = number(sourceUv, 0);
			double y1 = number(sourceUv, 1);
			double x2 = number(sourceUv, 2);
			double y2 = number(sourceUv, 3);
			JsonObject converted = new JsonObject();
			converted.add("uv", array(x1, y1));
			converted.add("uv_size", array(x2 - x1, y2 - y1));
			if (face.has("rotation")
					&& face.get("rotation").getAsInt() != 0) {
				converted.addProperty("uv_rotation",
						face.get("rotation").getAsInt());
			}
			uv.add(faceEntry.getKey(), converted);
		}
		if (!uv.isEmpty()) {
			cube.add("uv", uv);
		}
		return cube;
	}

	private static JsonObject buildGeometry() {
		JsonObject description = new JsonObject();
		description.addProperty("identifier", IDENTIFIER);
		description.addProperty("texture_width", TEXTURE_WIDTH);
		description.addProperty("texture_height", TEXTURE_HEIGHT);
		description.addProperty("visible_bounds_width", 6);
		description.addProperty("visible_bounds_height", 5);
		description.add("visible_bounds_offset", array(0, 0.5, 0));
		JsonObject geometry = new JsonObject();
		geometry.add("description", description);
		geometry.add("bones", listToArray(BONES));
		JsonArray geometries = new JsonArray();
		geometries.add(geometry);
		JsonObject document = new JsonObject();
		document.addProperty("format_version", "1.12.0");
		document.add("minecraft:geometry", geometries);
		return document;
	}

	private static JsonObject buildAnimations(JsonObject project) {
		Set<String> geometryBones = new HashSet<>();
		for (JsonObject bone : BONES) {
			geometryBones.add(bone.get("name").getAsString());
		}
		JsonObject animations = new JsonObject();
		List<String> pruned = new ArrayList<>();
		for (JsonElement element : project.getAsJsonArray("animations")) {
			JsonObject source = element.getAsJsonObject();
			String name = source.get("name").getAsString();
			JsonObject clip = new JsonObject();
			String loop = optional(source, "loop", "hold");
			if ("loop".equals(loop)) {
				clip.addProperty("loop", "loop");
			} else {
				clip.addProperty("loop", "hold_on_last_frame");
			}
			clip.addProperty("animation_length",
					number(source, "length", 0.0D));
			JsonObject bones = new JsonObject();
			JsonObject soundEffects = new JsonObject();
			JsonObject particleEffects = new JsonObject();
			JsonObject timeline = new JsonObject();
			for (JsonElement animatorElement : source
					.getAsJsonObject("animators").entrySet()
					.stream().map(Map.Entry::getValue).toList()) {
				JsonObject animator = animatorElement.getAsJsonObject();
				String type = optional(animator, "type", "");
				if ("bone".equals(type)) {
					String boneName = optional(animator, "name", "");
					if (!geometryBones.contains(boneName)) {
						pruned.add(name + "/" + boneName);
						continue;
					}
					JsonObject channels = convertBoneChannels(animator);
					if (!channels.isEmpty()) {
						bones.add(boneName, channels);
					}
				} else if ("effect".equals(type)) {
					convertEffectChannels(animator, soundEffects,
							particleEffects, timeline);
				}
			}
			if (!bones.isEmpty()) {
				clip.add("bones", bones);
			}
			if (!soundEffects.isEmpty()) {
				clip.add("sound_effects", soundEffects);
			}
			if (!particleEffects.isEmpty()) {
				clip.add("particle_effects", particleEffects);
			}
			if (!timeline.isEmpty()) {
				clip.add("timeline", timeline);
			}
			animations.add(name, clip);
		}
		if (!pruned.isEmpty()) {
			System.out.println("Pruned unsupported animation bones: "
					+ String.join(", ", pruned));
		}
		JsonObject document = new JsonObject();
		document.addProperty("format_version", "1.8.0");
		document.add("animations", animations);
		alignClipStart(animations, "GH_ATK_1",
				"GH_ATK_1_back-idle", "chest", "rotation");
		normalizeRotationComponent(animations, "GH_ATK_1",
				"Great_hammer", 0);
		return document;
	}

	private static void alignClipStart(JsonObject animations,
			String attackName, String recoveryName, String boneName,
			String channelName) {
		JsonObject attackChannel = animations
				.getAsJsonObject(attackName)
				.getAsJsonObject("bones")
				.getAsJsonObject(boneName)
				.getAsJsonObject(channelName);
		JsonObject recoveryChannel = animations
				.getAsJsonObject(recoveryName)
				.getAsJsonObject("bones")
				.getAsJsonObject(boneName)
				.getAsJsonObject(channelName);
		double lastTime = Double.NEGATIVE_INFINITY;
		JsonElement lastValue = null;
		for (var entry : attackChannel.entrySet()) {
			double time = Double.parseDouble(entry.getKey());
			if (time >= lastTime) {
				lastTime = time;
				lastValue = entry.getValue();
			}
		}
		if (lastValue == null) {
			return;
		}
		TreeMap<Double, JsonElement> frames = new TreeMap<>();
		for (var entry : recoveryChannel.entrySet()) {
			double time = Double.parseDouble(entry.getKey());
			if (time > 0.0D) {
				frames.put(time, entry.getValue().deepCopy());
			}
		}
		frames.put(0.0D, lastValue.deepCopy());
		for (String key : List.copyOf(recoveryChannel.keySet())) {
			recoveryChannel.remove(key);
		}
		for (var frame : frames.entrySet()) {
			recoveryChannel.add(timeKey(frame.getKey()),
					frame.getValue().deepCopy());
		}
	}

	private static void normalizeRotationComponent(
			JsonObject animations, String clipName, String boneName,
			int component) {
		JsonObject channel = animations.getAsJsonObject(clipName)
				.getAsJsonObject("bones").getAsJsonObject(boneName)
				.getAsJsonObject("rotation");
		for (var entry : channel.entrySet()) {
			JsonObject frame = entry.getValue().getAsJsonObject();
			JsonArray vector = frame.getAsJsonArray("vector");
			double value = vector.get(component).getAsDouble();
			while (value > 180.0D) {
				value -= 360.0D;
			}
			while (value < -180.0D) {
				value += 360.0D;
			}
			vector.set(component,
					new com.google.gson.JsonPrimitive(
							Math.rint(value * 100_000_000.0D)
									/ 100_000_000.0D));
		}
	}

	private static JsonObject convertBoneChannels(JsonObject animator) {
		Map<String, TreeMap<Double, JsonObject>> channels =
				new LinkedHashMap<>();
		Map<String, Set<Double>> stepped = new LinkedHashMap<>();
		JsonArray keyframes = animator.getAsJsonArray("keyframes");
		if (keyframes == null) {
			return new JsonObject();
		}
		for (JsonElement element : keyframes) {
			JsonObject keyframe = element.getAsJsonObject();
			String channel = optional(keyframe, "channel", "");
			if (!Set.of("rotation", "position", "scale")
					.contains(channel)) {
				continue;
			}
			JsonArray points = keyframe.getAsJsonArray("data_points");
			if (points == null || points.isEmpty()) {
				continue;
			}
			JsonObject point = points.get(points.size() - 1)
					.getAsJsonObject();
			double time = roundTime(number(keyframe, "time", 0.0D));
			double x = animationNumber(point, "x");
			double y = animationNumber(point, "y");
			double z = animationNumber(point, "z");
			if ("rotation".equals(channel)) {
				x = -x;
				y = -y;
			} else if ("position".equals(channel)) {
				x = -x;
			}
			JsonObject value = new JsonObject();
			value.add("vector", array(
					x, y, z));
			channels.computeIfAbsent(channel,
					ignored -> new TreeMap<>()).put(time, value);
			if ("step".equals(optional(keyframe,
					"interpolation", "linear"))) {
				stepped.computeIfAbsent(channel,
						ignored -> new HashSet<>()).add(time);
			}
		}
		JsonObject output = new JsonObject();
		for (var entry : channels.entrySet()) {
			TreeMap<Double, JsonObject> frames = entry.getValue();
			for (Double step : List.copyOf(
					stepped.getOrDefault(entry.getKey(), Set.of()))) {
				JsonObject value = frames.get(step);
				Double next = frames.higherKey(step);
				if (value == null || next == null) {
					continue;
				}
				double hold = roundTime(next - 0.0001D);
				if (hold > step && !frames.containsKey(hold)) {
					frames.put(hold, value.deepCopy());
				}
			}
			JsonObject channel = new JsonObject();
			for (var frame : frames.entrySet()) {
				channel.add(timeKey(frame.getKey()),
						frame.getValue().deepCopy());
			}
			output.add(entry.getKey(), channel);
		}
		return output;
	}

	private static void convertEffectChannels(JsonObject animator,
			JsonObject sounds, JsonObject particles, JsonObject timeline) {
		JsonArray keyframes = animator.getAsJsonArray("keyframes");
		if (keyframes == null) {
			return;
		}
		for (JsonElement element : keyframes) {
			JsonObject keyframe = element.getAsJsonObject();
			JsonArray points = keyframe.getAsJsonArray("data_points");
			if (points == null || points.isEmpty()) {
				continue;
			}
			JsonObject point = points.get(points.size() - 1)
					.getAsJsonObject();
			String time = timeKey(roundTime(
					number(keyframe, "time", 0.0D)));
			String channel = optional(keyframe, "channel", "");
			if ("sound".equals(channel)) {
				String effect = optional(point, "effect", "");
				if (!effect.isBlank()) {
					JsonObject sound = new JsonObject();
					sound.addProperty("effect", effect);
					String locator = optional(point, "locator", "");
					if (!locator.isBlank()) {
						sound.addProperty("locator", locator);
					}
					sounds.add(time, sound);
				}
			} else if ("particle".equals(channel)) {
				String effect = optional(point, "effect", "");
				if (!effect.isBlank()) {
					JsonObject particle = new JsonObject();
					particle.addProperty("effect", effect);
					String locator = optional(point, "locator", "");
					if (!locator.isBlank()) {
						particle.addProperty("locator", locator);
					}
					particles.add(time, particle);
				}
			} else if ("timeline".equals(channel)) {
				String script = optional(point, "script", "");
				if (!script.isBlank()) {
					timeline.addProperty(time,
							script.endsWith(";")
									? script.substring(0,
											script.length() - 1)
									: script);
				}
			}
		}
	}

	private static JsonObject buildItem() throws Exception {
		JsonObject item = read(ITEM_SOURCE);
		item.remove("credit");
		item.remove("groups");
		item.remove("format_version");
		JsonObject textures = new JsonObject();
		textures.addProperty("1",
				"mechaniciancombat:item/thunder_hammer");
		item.add("textures", textures);
		return item;
	}

	private static void deploy(Path geo, Path anim) throws Exception {
		for (Path root : RESOURCE_ROOTS) {
			Path assets = root.resolve(
					"assets/mechaniciancombat");
			copy(geo, assets.resolve(
					"geo/entity/thunder_hammer_rig.geo.json"));
			copy(anim, assets.resolve(
					"animations/entity/"
							+ "thunder_hammer_rig.animation.json"));
			copy(MAIN_TEXTURE, assets.resolve(
					"textures/entity/thunder_hammer.png"));
			copy(EFFECT_TEXTURE, assets.resolve(
					"textures/entity/thunder_hammer_effect.png"));
			copy(MAIN_TEXTURE, assets.resolve(
					"textures/item/thunder_hammer.png"));
			copy(OUTPUT.resolve("thunder_hammer.item.json"),
					assets.resolve(
							"models/item/thunder_hammer.json"));
		}
	}

	private static void copy(Path source, Path target) throws Exception {
		Files.createDirectories(target.getParent());
		Files.copy(source, target,
				StandardCopyOption.REPLACE_EXISTING);
	}

	private static JsonObject read(Path path) throws Exception {
		try (Reader reader = Files.newBufferedReader(
				path, StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(reader).getAsJsonObject();
		}
	}

	private static void write(Path path, JsonObject value)
			throws Exception {
		Files.createDirectories(path.getParent());
		Files.writeString(path, GSON.toJson(value),
				StandardCharsets.UTF_8);
	}

	private static String optional(JsonObject object, String name,
			String fallback) {
		JsonElement value = object.get(name);
		return value == null || value.isJsonNull()
				? fallback : value.getAsString();
	}

	private static double number(JsonObject object, String name,
			double fallback) {
		JsonElement value = object.get(name);
		return value == null || value.isJsonNull()
				? fallback : value.getAsDouble();
	}

	private static double animationNumber(JsonObject object, String name) {
		JsonElement value = object.get(name);
		if (value == null || value.isJsonNull()) {
			return 0.0D;
		}
		return Double.parseDouble(value.getAsString());
	}

	private static double roundTime(double value) {
		return Math.rint(value * 100_000.0D) / 100_000.0D;
	}

	private static String timeKey(double value) {
		return ("%.5f".formatted(value))
				.replaceAll("0+$", "")
				.replaceAll("\\.$", "");
	}

	private static double number(JsonArray array, int index) {
		return array.get(index).getAsDouble();
	}

	private static JsonArray mirroredPoint(JsonArray source) {
		if (source == null) {
			return array(0, 0, 0);
		}
		return array(-number(source, 0), number(source, 1),
				number(source, 2));
	}

	private static JsonArray mirroredRotation(JsonArray source) {
		if (source == null || source.isEmpty()) {
			return null;
		}
		JsonArray result = array(-number(source, 0),
				number(source, 1), number(source, 2));
		return result.get(0).getAsDouble() == 0.0D
				&& result.get(1).getAsDouble() == 0.0D
				&& result.get(2).getAsDouble() == 0.0D
				? null : result;
	}

	private static JsonArray array(double... values) {
		JsonArray array = new JsonArray();
		for (double value : values) {
			double rounded = Math.rint(value * 100_000_000.0D)
					/ 100_000_000.0D;
			if (Math.abs(rounded - Math.rint(rounded)) < 1.0E-9D) {
				array.add((int) Math.rint(rounded));
			} else {
				array.add(rounded);
			}
		}
		return array;
	}

	private static JsonArray listToArray(List<JsonObject> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private BuildThunderHammerAssets() {
	}
}
