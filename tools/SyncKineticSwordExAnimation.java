import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Adds the authored GS_ATK_6_EX clip without replacing unrelated Kinetic
 * Sword clips that contain runtime-specific tuning.
 */
public final class SyncKineticSwordExAnimation {
    private static final String CLIP = "GS_ATK_6_EX";
    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            throw new IllegalArgumentException(
                    "usage: SyncKineticSwordExAnimation <source>"
                            + " <target> <target> [...]");
        }
        JsonObject source = read(args[0]).getAsJsonObject("animations")
                .getAsJsonObject(CLIP);
        if (source == null) {
            throw new IllegalStateException(
                    "Missing source animation " + CLIP);
        }

        JsonObject canonical = read(args[1]);
        for (int index = 2; index < args.length; index++) {
            if (!canonical.equals(read(args[index]))) {
                throw new IllegalStateException(
                        "Target animation documents differ: "
                                + args[1] + " vs " + args[index]);
            }
        }

        JsonObject animations = canonical.getAsJsonObject("animations");
        animations.add(CLIP, convertClip(source));
        write(args[1], canonical);
        for (int index = 2; index < args.length; index++) {
            write(args[index], canonical);
        }
        System.out.println("Added " + CLIP + " length="
                + source.get("animation_length").getAsDouble()
                + " animations=" + animations.size());
    }

    private static JsonObject convertClip(JsonObject source) {
        JsonObject clip = new JsonObject();
        for (String property : new String[]{
                "loop", "animation_length", "sound_effects", "timeline"}) {
            if (source.has(property)) {
                clip.add(property, source.get(property).deepCopy());
            }
        }

        JsonObject sourceBones = source.getAsJsonObject("bones");
        JsonObject bones = new JsonObject();
        for (var boneEntry : sourceBones.entrySet()) {
            JsonObject sourceChannels =
                    boneEntry.getValue().getAsJsonObject();
            JsonObject channels = new JsonObject();
            for (var channelEntry : sourceChannels.entrySet()) {
                channels.add(channelEntry.getKey(),
                        convertChannel(channelEntry.getValue()));
            }
            bones.add(boneEntry.getKey(), channels);
        }
        clip.add("bones", bones);
        return clip;
    }

    private static JsonElement convertChannel(JsonElement source) {
        if (source.isJsonArray()) {
            return vector(source.getAsJsonArray());
        }
        if (!source.isJsonObject()) {
            return source.deepCopy();
        }
        JsonObject sourceObject = source.getAsJsonObject();
        if (sourceObject.has("vector")) {
            return sourceObject.deepCopy();
        }
        JsonObject converted = new JsonObject();
        for (var entry : sourceObject.entrySet()) {
            JsonElement value = entry.getValue();
            if (value.isJsonArray()) {
                converted.add(entry.getKey(),
                        vector(value.getAsJsonArray()));
            } else if (value.isJsonObject()
                    && value.getAsJsonObject().has("post")) {
                converted.add(entry.getKey(), vector(
                        value.getAsJsonObject().getAsJsonArray("post")));
            } else {
                converted.add(entry.getKey(), value.deepCopy());
            }
        }
        return converted;
    }

    private static JsonObject vector(JsonArray values) {
        JsonObject vector = new JsonObject();
        vector.add("vector", values.deepCopy());
        return vector;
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

    private SyncKineticSwordExAnimation() {
    }
}
