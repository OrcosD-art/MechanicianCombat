import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Replaces only the authored ATK6 finisher and EX finisher clips.
 */
public final class SyncKineticSwordExCombatAnimations {
    private static final List<String> CLIPS =
            List.of("GS_ATK_6", "GS_ATK_6_EX");
    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            throw new IllegalArgumentException(
                    "usage: SyncKineticSwordExCombatAnimations <source>"
                            + " <target> <target> [...]");
        }
        JsonObject source = read(args[0]).getAsJsonObject("animations");
        JsonObject canonical = read(args[1]);
        for (int index = 2; index < args.length; index++) {
            if (!canonical.equals(read(args[index]))) {
                throw new IllegalStateException(
                        "Target animation documents differ: "
                                + args[1] + " vs " + args[index]);
            }
        }

        JsonObject targets = canonical.getAsJsonObject("animations");
        for (String clipName : CLIPS) {
            JsonObject clip = source.getAsJsonObject(clipName);
            if (clip == null) {
                throw new IllegalStateException(
                        "Missing source animation " + clipName);
            }
            targets.add(clipName, convertClip(clip));
        }

        write(args[1], canonical);
        for (int index = 2; index < args.length; index++) {
            write(args[index], canonical);
        }
        System.out.println("Synced " + CLIPS
                + " animations=" + targets.size());
    }

    private static JsonObject convertClip(JsonObject source) {
        JsonObject clip = new JsonObject();
        for (String property : new String[]{
                "loop", "animation_length", "sound_effects", "timeline"}) {
            if (source.has(property)) {
                clip.add(property, source.get(property).deepCopy());
            }
        }
        JsonObject bones = new JsonObject();
        for (var boneEntry : source.getAsJsonObject("bones").entrySet()) {
            JsonObject channels = new JsonObject();
            for (var channelEntry
                    : boneEntry.getValue().getAsJsonObject().entrySet()) {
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

    private SyncKineticSwordExCombatAnimations() {
    }
}
