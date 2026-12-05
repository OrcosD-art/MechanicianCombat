import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Synchronizes only the Veritas gun subtree, atlas and gun deformation clips.
 */
public final class SyncVeritasGunUpdate {
    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping().create();
    private static final List<String> SOURCE_CLIPS = List.of(
            "Focus_ready", "Focus_over", "open", "close");

    public static void main(String[] args) throws Exception {
        if (args.length != 6) {
            throw new IllegalArgumentException(
                    "usage: SyncVeritasGunUpdate <sourceAnimation>"
                            + " <generatedGeo> <generatedTexture>"
                            + " <targetAnimation> <targetGeo> <targetTexture>");
        }
        JsonObject sourceAnimation = read(args[0]);
        JsonObject generatedGeo = read(args[1]);
        JsonObject targetAnimation = read(args[3]);
        JsonObject targetGeo = read(args[4]);

        JsonArray generatedBones = geometryBones(generatedGeo);
        Set<String> generatedGunBones =
                gunSubtreeNames(generatedBones);
        JsonArray targetBones = geometryBones(targetGeo);
        Set<String> targetGunBones = gunSubtreeNames(targetBones);

        JsonArray mergedBones = new JsonArray();
        for (JsonElement element : targetBones) {
            String name = element.getAsJsonObject()
                    .get("name").getAsString();
            if (!targetGunBones.contains(name)) {
                mergedBones.add(element.deepCopy());
            }
        }
        for (JsonElement element : generatedBones) {
            String name = element.getAsJsonObject()
                    .get("name").getAsString();
            if (generatedGunBones.contains(name)) {
                mergedBones.add(element.deepCopy());
            }
        }
        geometryRoot(targetGeo).add("bones", mergedBones);

        JsonObject sourceAnimations =
                sourceAnimation.getAsJsonObject("animations");
        JsonObject targetAnimations =
                targetAnimation.getAsJsonObject("animations");
        for (String clipName : SOURCE_CLIPS) {
            JsonObject sourceClip =
                    sourceAnimations.getAsJsonObject(clipName);
            JsonObject targetClip =
                    targetAnimations.getAsJsonObject(clipName);
            if (sourceClip == null || targetClip == null) {
                throw new IllegalStateException(
                        "Missing animation " + clipName);
            }
            JsonObject sourceBones =
                    sourceClip.getAsJsonObject("bones");
            JsonObject targetClipBones =
                    targetClip.getAsJsonObject("bones");
            for (Map.Entry<String, JsonElement> entry
                    : sourceBones.entrySet()) {
                if (generatedGunBones.contains(entry.getKey())) {
                    targetClipBones.add(entry.getKey(),
                            entry.getValue().deepCopy());
                }
            }
        }

        rebuildOpenHold(targetAnimations);
        rebuildQuickReady(targetAnimations);

        write(args[3], targetAnimation);
        write(args[4], targetGeo);
        Files.copy(Path.of(args[2]), Path.of(args[5]),
                StandardCopyOption.REPLACE_EXISTING);
        System.out.println("gunBones=" + generatedGunBones.size()
                + " animations=" + targetAnimations.size()
                + " updatedClips=" + String.join(",", SOURCE_CLIPS)
                + ",gun_open_hold,Focus_ready_quick");
    }

    private static void rebuildOpenHold(JsonObject animations) {
        JsonObject open = animations.getAsJsonObject("open");
        JsonObject hold = animations.getAsJsonObject("gun_open_hold");
        if (open == null || hold == null) {
            throw new IllegalStateException(
                    "Missing open or gun_open_hold");
        }
        JsonObject holdBones = new JsonObject();
        JsonObject openBones = open.getAsJsonObject("bones");
        for (Map.Entry<String, JsonElement> entry
                : openBones.entrySet()) {
            String boneName = entry.getKey();
            if ("gun".equals(boneName) || "fire".equals(boneName)) {
                continue;
            }
            JsonObject sourceBone = entry.getValue().getAsJsonObject();
            JsonObject constantBone = new JsonObject();
            for (Map.Entry<String, JsonElement> channel
                    : sourceBone.entrySet()) {
                JsonElement terminal =
                        terminalValue(channel.getValue());
                if (terminal != null) {
                    constantBone.add(channel.getKey(), terminal);
                }
            }
            if (!constantBone.isEmpty()) {
                holdBones.add(boneName, constantBone);
            }
        }
        JsonObject existingBones = hold.getAsJsonObject("bones");
        if (existingBones != null
                && existingBones.has("gun")) {
            holdBones.add("gun",
                    existingBones.get("gun").deepCopy());
        }
        hold.add("bones", holdBones);
    }

    private static void rebuildQuickReady(JsonObject animations) {
        JsonObject ready = animations.getAsJsonObject("Focus_ready");
        JsonObject quick = animations.getAsJsonObject("Focus_ready_quick");
        if (ready == null || quick == null) {
            throw new IllegalStateException(
                    "Missing Focus_ready or Focus_ready_quick");
        }
        JsonObject replacement = ready.deepCopy();
        double oldLength = ready.get("animation_length").getAsDouble();
        double newLength = quick.get("animation_length").getAsDouble();
        double factor = newLength / oldLength;
        replacement.addProperty("animation_length", newLength);

        JsonObject bones = replacement.getAsJsonObject("bones");
        for (Map.Entry<String, JsonElement> bone
                : bones.entrySet()) {
            JsonObject channels = bone.getValue().getAsJsonObject();
            for (Map.Entry<String, JsonElement> channel
                    : new ArrayList<>(channels.entrySet())) {
                channels.add(channel.getKey(),
                        scaleTimed(channel.getValue(), factor));
            }
        }
        for (String section : List.of(
                "sound_effects", "particle_effects", "timeline")) {
            if (replacement.has(section)) {
                replacement.add(section, scaleTimed(
                        replacement.get(section), factor));
            }
        }
        animations.add("Focus_ready_quick", replacement);
    }

    private static JsonElement scaleTimed(JsonElement source,
            double factor) {
        if (source == null || !source.isJsonObject()) {
            return source == null ? null : source.deepCopy();
        }
        JsonObject object = source.getAsJsonObject();
        if (object.has("vector")) {
            return object.deepCopy();
        }
        TreeMap<Double, JsonElement> timed = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry
                : object.entrySet()) {
            try {
                timed.put(Double.parseDouble(entry.getKey()),
                        entry.getValue().deepCopy());
            } catch (NumberFormatException ignored) {
                return object.deepCopy();
            }
        }
        JsonObject scaled = new JsonObject();
        for (Map.Entry<Double, JsonElement> entry : timed.entrySet()) {
            scaled.add(time(entry.getKey() * factor),
                    entry.getValue());
        }
        return scaled;
    }

    private static JsonElement terminalValue(JsonElement source) {
        if (source == null || !source.isJsonObject()) {
            return source == null ? null : source.deepCopy();
        }
        JsonObject object = source.getAsJsonObject();
        if (object.has("vector")) {
            return object.deepCopy();
        }
        TreeMap<Double, JsonElement> timed = new TreeMap<>();
        for (Map.Entry<String, JsonElement> entry
                : object.entrySet()) {
            try {
                timed.put(Double.parseDouble(entry.getKey()),
                        entry.getValue());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        if (timed.isEmpty()) {
            return null;
        }
        JsonElement value = timed.lastEntry().getValue();
        if (value.isJsonObject()
                && value.getAsJsonObject().has("post")) {
            value = value.getAsJsonObject().get("post");
        }
        JsonObject constant = new JsonObject();
        constant.add("vector", value.deepCopy());
        return constant;
    }

    private static Set<String> gunSubtreeNames(JsonArray bones) {
        Map<String, String> parents = new HashMap<>();
        for (JsonElement element : bones) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            if (bone.has("parent")) {
                parents.put(name, bone.get("parent").getAsString());
            }
        }
        Set<String> result = new HashSet<>();
        for (JsonElement element : bones) {
            String name = element.getAsJsonObject()
                    .get("name").getAsString();
            String current = name;
            while (current != null) {
                if ("gun".equals(current)) {
                    result.add(name);
                    break;
                }
                current = parents.get(current);
            }
        }
        return result;
    }

    private static JsonArray geometryBones(JsonObject geometry) {
        return geometryRoot(geometry).getAsJsonArray("bones");
    }

    private static JsonObject geometryRoot(JsonObject geometry) {
        return geometry.getAsJsonArray("minecraft:geometry")
                .get(0).getAsJsonObject();
    }

    private static String time(double value) {
        String text = String.format(Locale.ROOT, "%.5f", value);
        text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
        return text.isEmpty() ? "0" : text;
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

    private SyncVeritasGunUpdate() {
    }
}
