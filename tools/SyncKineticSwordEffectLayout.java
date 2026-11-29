import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Syncs the external EFFECT hierarchy and its stepped attack animations from
 * the updated Kinetic Sword source while preserving the existing sword/body
 * geometry and all non-effect animation channels.
 */
public final class SyncKineticSwordEffectLayout {
	private static final Gson GSON = new GsonBuilder()
			.disableHtmlEscaping().create();
	private static final List<String> CHANNELS =
			List.of("rotation", "position", "scale");

	public static void main(String[] args) throws Exception {
		if (args.length != 5) {
			throw new IllegalArgumentException(
					"usage: SyncKineticSwordEffectLayout <bbmodel> <geo>"
							+ " <animation> <effect1Png> <effect2Png>");
		}
		JsonObject model = read(args[0]);
		JsonObject geometry = read(args[1]);
		JsonObject animation = read(args[2]);
		Set<String> effectBones = syncGeometry(model, geometry);
		syncAnimations(model, animation, effectBones);
		write(args[1], geometry);
		write(args[2], animation);
		writeTexture(model, 4, Path.of(args[3]));
		writeTexture(model, 5, Path.of(args[4]));
		System.out.println("Synced external Kinetic Sword effect layout: "
				+ effectBones);
	}

	private static Set<String> syncGeometry(JsonObject model,
			JsonObject geometry) {
		JsonObject root = geometry.getAsJsonArray("minecraft:geometry")
				.get(0).getAsJsonObject();
		JsonArray bones = root.getAsJsonArray("bones");
		List<JsonElement> kept = new ArrayList<>();
		for (JsonElement element : bones) {
			String name = element.getAsJsonObject()
					.get("name").getAsString();
			if (!isEffectBone(name)) {
				kept.add(element);
			}
		}
		while (!bones.isEmpty()) {
			bones.remove(0);
		}
		kept.forEach(bones::add);
		JsonObject effect = findGroup(model.getAsJsonArray("outliner"),
				"EFFECT");
		if (effect == null) {
			throw new IllegalStateException("Missing EFFECT group");
		}
		Map<String, JsonObject> elements = new LinkedHashMap<>();
		for (JsonElement element : model.getAsJsonArray("elements")) {
			JsonObject cube = element.getAsJsonObject();
			elements.put(cube.get("uuid").getAsString(), cube);
		}
		Set<String> names = new HashSet<>();
		names.add("EFFECT");
		bones.add(effectBone(effect, null, new JsonArray()));
		for (JsonElement child : effect.getAsJsonArray("children")) {
			if (!child.isJsonObject()) {
				continue;
			}
			JsonObject group = child.getAsJsonObject();
			String name = group.get("name").getAsString();
			JsonArray cubes = new JsonArray();
			collectCubes(group.getAsJsonArray("children"), elements, cubes);
			names.add(name);
			bones.add(effectBone(group, "EFFECT", cubes));
		}
		return names;
	}

	private static JsonObject effectBone(JsonObject group, String parent,
			JsonArray cubes) {
		JsonObject bone = new JsonObject();
		bone.addProperty("name", group.get("name").getAsString());
		if (parent != null) {
			bone.addProperty("parent", parent);
		}
		JsonArray origin = group.getAsJsonArray("origin");
		bone.add("pivot", array(-number(origin, 0), number(origin, 1),
				number(origin, 2)));
		if (!cubes.isEmpty()) {
			bone.add("cubes", cubes);
		}
		return bone;
	}

	private static void syncAnimations(JsonObject model,
			JsonObject animation, Set<String> effectBones) {
		JsonObject targets = animation.getAsJsonObject("animations");
		for (JsonElement element : model.getAsJsonArray("animations")) {
			JsonObject source = element.getAsJsonObject();
			JsonObject target = targets.getAsJsonObject(
					source.get("name").getAsString());
			if (target == null) {
				continue;
			}
			JsonObject bones = target.has("bones")
					? target.getAsJsonObject("bones") : new JsonObject();
			target.add("bones", bones);
			bones.remove("rotate_effect");
			List<String> remove = new ArrayList<>();
			for (String bone : bones.keySet()) {
				if (bone.startsWith("effect_step_")) {
					remove.add(bone);
				}
			}
			remove.forEach(bones::remove);

			for (Map.Entry<String, JsonElement> entry
					: source.getAsJsonObject("animators").entrySet()) {
				JsonObject animator = entry.getValue().getAsJsonObject();
				String name = animator.has("name")
						? animator.get("name").getAsString() : "";
				if (!effectBones.contains(name)
						|| !"bone".equals(optional(animator, "type", ""))) {
					continue;
				}
				JsonObject channels = copyBoneChannels(animator);
				if (!channels.isEmpty()) {
					bones.add(name, channels);
				}
			}
			if (source.has("length")) {
				target.add("animation_length",
						source.get("length").deepCopy());
			}
		}
	}

	private static JsonObject copyBoneChannels(JsonObject animator) {
		Map<String, TreeMap<Double, JsonArray>> channels =
				new LinkedHashMap<>();
		Map<String, Set<Double>> stepped = new LinkedHashMap<>();
		for (JsonElement frameElement
				: animator.getAsJsonArray("keyframes")) {
			JsonObject frame = frameElement.getAsJsonObject();
			String channel = frame.get("channel").getAsString();
			if (!CHANNELS.contains(channel)) {
				continue;
			}
			JsonArray points = frame.getAsJsonArray("data_points");
			if (points == null || points.isEmpty()) {
				continue;
			}
			JsonObject point = points.get(points.size() - 1)
					.getAsJsonObject();
			double time = rounded(frame.get("time").getAsDouble());
			channels.computeIfAbsent(channel,
					ignored -> new TreeMap<>()).put(time,
					array(number(point, "x"), number(point, "y"),
							number(point, "z")));
			if ("step".equals(optional(frame, "interpolation", "linear"))) {
				stepped.computeIfAbsent(channel,
						ignored -> new HashSet<>()).add(time);
			}
		}
		JsonObject output = new JsonObject();
		for (Map.Entry<String, TreeMap<Double, JsonArray>> entry
				: channels.entrySet()) {
			TreeMap<Double, JsonArray> frames = entry.getValue();
			bakeSteps(frames, stepped.getOrDefault(entry.getKey(),
					Set.of()));
			JsonObject channel = new JsonObject();
			for (Map.Entry<Double, JsonArray> frame : frames.entrySet()) {
				channel.add(time(frame.getKey()),
						frame.getValue().deepCopy());
			}
			output.add(entry.getKey(), channel);
		}
		return output;
	}

	private static void bakeSteps(TreeMap<Double, JsonArray> frames,
			Set<Double> stepped) {
		for (Double step : List.copyOf(stepped)) {
			JsonArray value = frames.get(step);
			Double next = frames.higherKey(step);
			if (value == null || next == null) {
				continue;
			}
			double hold = rounded(next - 0.0001D);
			if (hold > step && !frames.containsKey(hold)) {
				frames.put(hold, value.deepCopy());
			}
		}
	}

	private static void collectCubes(JsonArray children,
			Map<String, JsonObject> elements, JsonArray output) {
		for (JsonElement child : children) {
			if (child.isJsonPrimitive()) {
				JsonObject source = elements.get(child.getAsString());
				if (source != null) {
					output.add(convertCube(source));
				}
				continue;
			}
			JsonObject group = child.getAsJsonObject();
			JsonArray nested = group.getAsJsonArray("children");
			if (nested != null) {
				collectCubes(nested, elements, output);
			}
		}
	}

	private static JsonObject convertCube(JsonObject source) {
		JsonArray from = source.getAsJsonArray("from");
		JsonArray to = source.getAsJsonArray("to");
		JsonObject cube = new JsonObject();
		cube.add("origin", array(-number(to, 0), number(from, 1),
				number(from, 2)));
		cube.add("size", array(number(to, 0) - number(from, 0),
				number(to, 1) - number(from, 1),
				number(to, 2) - number(from, 2)));
		if (source.has("rotation")) {
			JsonArray rotation = source.getAsJsonArray("rotation");
			if (!rotation.isEmpty()) {
				cube.add("rotation", rotation.deepCopy());
			}
		}
		JsonObject faces = new JsonObject();
		for (Map.Entry<String, JsonElement> entry
				: source.getAsJsonObject("faces").entrySet()) {
			JsonObject face = entry.getValue().getAsJsonObject();
			JsonElement texture = face.get("texture");
			if (texture == null || texture.isJsonNull()) {
				continue;
			}
			JsonArray uv = face.getAsJsonArray("uv");
			JsonObject converted = new JsonObject();
			double u0 = Math.min(number(uv, 0), number(uv, 2));
			double v0 = Math.min(number(uv, 1), number(uv, 3));
			double u1 = Math.max(number(uv, 0), number(uv, 2));
			double v1 = Math.max(number(uv, 1), number(uv, 3));
			converted.add("uv", array(u0, v0));
			converted.add("uv_size", array(
					u1 - u0, v1 - v0));
			if (face.has("rotation")) {
				converted.add("uv_rotation",
						face.get("rotation").deepCopy());
			}
			faces.add(entry.getKey(), converted);
		}
		cube.add("uv", faces);
		return cube;
	}

	private static JsonObject findGroup(JsonArray nodes, String name) {
		for (JsonElement element : nodes) {
			if (!element.isJsonObject()) {
				continue;
			}
			JsonObject group = element.getAsJsonObject();
			if (name.equals(group.get("name").getAsString())) {
				return group;
			}
			JsonArray children = group.getAsJsonArray("children");
			if (children != null) {
				JsonObject found = findGroup(children, name);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private static boolean isEffectBone(String name) {
		return "rotate_effect".equals(name)
				|| "EFFECT".equals(name)
				|| name.startsWith("effect_step_")
				|| name.matches("ATK_[1-8](-2)?");
	}

	private static void writeTexture(JsonObject model, int index, Path output)
			throws Exception {
		JsonObject texture = null;
		for (JsonElement element : model.getAsJsonArray("textures")) {
			JsonObject candidate = element.getAsJsonObject();
			if (candidate.get("id").getAsInt() == index) {
				texture = candidate;
				break;
			}
		}
		if (texture == null) {
			throw new IllegalStateException("Missing texture id " + index);
		}
		String source = texture.get("source").getAsString();
		int comma = source.indexOf(',');
		byte[] bytes = Base64.getDecoder()
				.decode(source.substring(comma + 1));
		Files.createDirectories(output.getParent());
		Files.write(output, bytes);
	}

	private static JsonObject read(String path) throws Exception {
		return JsonParser.parseString(Files.readString(Path.of(path),
				StandardCharsets.UTF_8)).getAsJsonObject();
	}

	private static void write(String path, JsonObject document)
			throws Exception {
		Files.writeString(Path.of(path), GSON.toJson(document),
				StandardCharsets.UTF_8);
	}

	private static String optional(JsonObject object, String name,
			String fallback) {
		JsonElement value = object.get(name);
		return value == null || value.isJsonNull() ? fallback
				: value.getAsString();
	}

	private static double number(JsonArray array, int index) {
		return array.get(index).getAsDouble();
	}

	private static double number(JsonObject object, String name) {
		return object.get(name).getAsDouble();
	}

	private static JsonArray array(double... values) {
		JsonArray array = new JsonArray();
		for (double value : values) {
			array.add(value);
		}
		return array;
	}

	private static String time(double value) {
		String text = String.format(Locale.ROOT, "%.5f", value);
		text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
		return text.isEmpty() ? "0" : text;
	}

	private static double rounded(double value) {
		return Math.round(value * 10_000.0D) / 10_000.0D;
	}

	private SyncKineticSwordEffectLayout() {
	}
}
