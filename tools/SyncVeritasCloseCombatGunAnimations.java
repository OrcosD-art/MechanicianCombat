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
import java.util.List;
import java.util.Set;

/**
 * Replaces only the gun subtree channels in the melee animation clips.
 *
 * The source is the raw GeckoLib animation emitted by Blockbench from
 * close_combat.bbmodel. Animation length, loop mode, events, timeline and all
 * player/effect bones remain owned by the target animation document.
 */
public final class SyncVeritasCloseCombatGunAnimations {
    private static final Set<String> GUN_BONES = Set.of(
            "gun",
            "barrel",
            "change1",
            "change2_left",
            "change2_right",
            "blade_1",
            "blade_2",
            "fire",
            "fire1",
            "fire2",
            "fire3",
            "fire4",
            "stock",
            "bone",
            "locator",
            "aim");

    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            throw new IllegalArgumentException(
                    "usage: SyncVeritasCloseCombatGunAnimations"
                            + " <sourceRawAnimation> <targetAnimation>"
                            + " <targetAnimation> [...]");
        }

        JsonObject sourceDocument = read(args[0]);
        JsonObject sourceAnimations =
                sourceDocument.getAsJsonObject("animations");
        if (sourceAnimations == null) {
            throw new IllegalStateException(
                    "Source has no animations object: " + args[0]);
        }

        JsonObject canonicalTarget = read(args[1]);
        for (int index = 2; index < args.length; index++) {
            JsonObject otherTarget = read(args[index]);
            if (!canonicalTarget.equals(otherTarget)) {
                throw new IllegalStateException(
                        "Target animation documents differ before sync: "
                                + args[1] + " vs " + args[index]);
            }
        }

        JsonObject targetAnimations =
                canonicalTarget.getAsJsonObject("animations");
        if (targetAnimations == null) {
            throw new IllegalStateException(
                    "Target has no animations object: " + args[1]);
        }

        List<String> updatedClips = new ArrayList<>();
        int removedChannels = 0;
        int addedChannels = 0;

        for (var sourceEntry : sourceAnimations.entrySet()) {
            String clipName = sourceEntry.getKey();
            // "1" is an unsaved/numeric work animation in Blockbench, not a
            // runtime clip. Do not introduce it into the mod animation file.
            if ("1".equals(clipName)
                    || !targetAnimations.has(clipName)) {
                continue;
            }

            JsonObject sourceClip =
                    sourceEntry.getValue().getAsJsonObject();
            JsonObject sourceBones =
                    sourceClip.getAsJsonObject("bones");
            JsonObject targetClip =
                    targetAnimations.getAsJsonObject(clipName);
            JsonObject targetBones =
                    targetClip.getAsJsonObject("bones");
            if (sourceBones == null || targetBones == null) {
                continue;
            }

            List<String> existingGunChannels = new ArrayList<>();
            for (String boneName : targetBones.keySet()) {
                if (GUN_BONES.contains(boneName)) {
                    existingGunChannels.add(boneName);
                }
            }
            for (String boneName : existingGunChannels) {
                targetBones.remove(boneName);
                removedChannels++;
            }

            int clipAdded = 0;
            for (var boneEntry : sourceBones.entrySet()) {
                if (!GUN_BONES.contains(boneEntry.getKey())
                        || boneEntry.getValue().isJsonNull()) {
                    continue;
                }
                targetBones.add(boneEntry.getKey(),
                        convertChannel(boneEntry.getValue()));
                clipAdded++;
            }
            addedChannels += clipAdded;
            updatedClips.add(clipName + "(" + clipAdded + ")");
        }

        write(args[1], canonicalTarget);
        for (int index = 2; index < args.length; index++) {
            write(args[index], canonicalTarget);
        }

        System.out.println("clips=" + updatedClips.size());
        System.out.println("updated=" + String.join(",", updatedClips));
        System.out.println("removedGunChannels=" + removedChannels);
        System.out.println("addedGunChannels=" + addedChannels);
        System.out.println("animations=" + targetAnimations.size());
    }

    /**
     * Bedrock accepts bare vectors, while this mod's generated clips use
     * {"vector": [...]} entries. Convert only vector payloads and leave
     * interpolation objects and Molang strings intact.
     */
    private static JsonElement convertChannel(JsonElement source) {
        if (source.isJsonArray()) {
            JsonObject vector = new JsonObject();
            vector.add("vector", source.deepCopy());
            return vector;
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
                JsonObject vector = new JsonObject();
                vector.add("vector", value.deepCopy());
                converted.add(entry.getKey(), vector);
            } else if (value.isJsonObject()
                    && (value.getAsJsonObject().has("pre")
                    || value.getAsJsonObject().has("post"))) {
                JsonObject transition = new JsonObject();
                for (var transitionEntry
                        : value.getAsJsonObject().entrySet()) {
                    JsonElement transitionValue =
                            transitionEntry.getValue();
                    if (transitionValue.isJsonArray()) {
                        JsonArray copy = transitionValue.getAsJsonArray()
                                .deepCopy();
                        transition.add(transitionEntry.getKey(), copy);
                    } else {
                        transition.add(transitionEntry.getKey(),
                                transitionValue.deepCopy());
                    }
                }
                converted.add(entry.getKey(), transition);
            } else {
                converted.add(entry.getKey(), value.deepCopy());
            }
        }
        return converted;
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

    private SyncVeritasCloseCombatGunAnimations() {
    }
}
