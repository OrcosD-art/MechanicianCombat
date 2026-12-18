const job = globalThis.__BB_JOB;
if (!job) throw new Error("set globalThis.__BB_JOB first");

async function ensureGeckoLib() {
    if (Object.keys(BarItems || {}).some(key => /^export_geckolib/.test(key))) {
        return "already loaded";
    }
    function findGecko() {
        const plugins = Plugins.all || [];
        return plugins.filter(plugin =>
                plugin && plugin.id === "animation_utils")[0]
            || plugins.filter(plugin =>
                plugin && plugin.id === "geckolib")[0]
            || plugins.animation_utils
            || plugins.geckolib
            || null;
    }
    if (Plugins.loading_promise) {
        try { await Plugins.loading_promise; } catch (e) { /* ignore */ }
    }
    let plugin = findGecko();
    for (let attempt = 0; !plugin && attempt < 30; attempt++) {
        await new Promise(resolve => setTimeout(resolve, 500));
        plugin = findGecko();
    }
    if (!plugin) throw new Error("GeckoLib is absent from plugin catalog");
    await plugin.load(
        "D:/codex/mod/rebuild/tools/geckolib_legacy_412.js");
    for (let attempt = 0; attempt < 30; attempt++) {
        if (Object.keys(BarItems || {}).some(key =>
                /^export_geckolib/.test(key))) {
            return "loaded";
        }
        await new Promise(resolve => setTimeout(resolve, 500));
    }
    throw new Error("GeckoLib export actions did not register");
}

let geckoStatus;
try {
    geckoStatus = await ensureGeckoLib();
} catch (error) {
    geckoStatus = "unavailable; using compileBedrockAnimation fallback: "
        + String(error && (error.message || error));
}
if (!globalThis.__BB_PROJECT_PRELOADED) {
    if (Project && Project.close) {
        try { Project.close(true); } catch (e) { /* ignore */ }
    }
    setupProject("free");
    Codecs.project.parse(job.modelJson,
        (job.name || "KineticSword") + ".bbmodel");
    Canvas.updateAll();
}

let formatError = null;
try {
    const geckoFormat = Formats && (
        Formats.animated_entity_model
        || Formats.geckolib_model
        || Object.values(Formats).find(format =>
            format && (format.id === "animated_entity_model"
                || format.id === "geckolib_model"))
    );
    if (geckoFormat) {
        if (typeof geckoFormat.select === "function") geckoFormat.select();
        Project.format = geckoFormat;
    }
} catch (e) {
    formatError = String(e && (e.stack || e.message) || e);
}
Canvas.updateAll();

globalThis.__BB_EXPORTS = [];
if (!globalThis.__BB_EXPORT_STUBBED) {
    Blockbench.export = async function (opts) {
        globalThis.__BB_EXPORTS.push({
            name: opts && opts.name,
            type: opts && opts.type,
            content: opts && opts.content,
        });
        return (opts && opts.name) || "stubbed";
    };
    globalThis.__BB_EXPORT_STUBBED = true;
}

async function fire(id) {
    const act = BarItems[id];
    if (!act) return id + ": missing";
    if (typeof act.condition === "function" && !act.condition()) {
        return id + ": condition=false";
    }
    const before = globalThis.__BB_EXPORTS.length;
    try {
        const result = act.click();
        if (result && typeof result.then === "function") await result;
    } catch (e) {
        // Export actions can reject after the download dialog has already
        // delivered the content to the stub.
    }
    await new Promise(resolve => setTimeout(resolve, 2500));
    for (let round = 0; round < 2; round++) {
        if (!Dialog.open) break;
        const visible = [...document.querySelectorAll("button, .btn")]
            .filter(button => button.offsetParent !== null);
        const pick = visible.find(button =>
                /^confirm$/i.test((button.textContent || "").trim()))
            || visible.find(button =>
                /^(export|save)$/i.test((button.textContent || "").trim()))
            || visible.find(button =>
                /^ok$/i.test((button.textContent || "").trim()));
        try {
            if (pick) pick.click();
            else Dialog.open.confirm();
        } catch (e) { /* ignore */ }
        await new Promise(resolve => setTimeout(resolve, 1800));
    }
    return id + ": new exports " + (globalThis.__BB_EXPORTS.length - before);
}

const log = [await fire("export_geckolib_animations")];
if (globalThis.__BB_EXPORTS.length === 0) {
    log.push(await fire("export_animation_file"));
}

function timeKey(value) {
    return value.toFixed(5).replace(/0+$/, "").replace(/\.$/, "") || "0";
}

function sourceSteps(model) {
    const steps = new Map();
    for (const animation of model.animations || []) {
        for (const animator of Object.values(animation.animators || {})) {
            if (!animator || animator.type !== "bone" || !animator.name) continue;
            for (const keyframe of animator.keyframes || []) {
                if (String(keyframe.interpolation || "").toLowerCase() !== "step") {
                    continue;
                }
                const mapKey = animator.name + "\u0000" + keyframe.channel;
                if (!steps.has(mapKey)) steps.set(mapKey, new Set());
                steps.get(mapKey).add(Number(Number(keyframe.time || 0).toFixed(4)));
            }
        }
    }
    return steps;
}

function sourceTimelines(model) {
    const timelines = {};
    for (const animation of model.animations || []) {
        const events = {};
        for (const animator of Object.values(animation.animators || {})) {
            if (!animator || animator.type !== "effect") continue;
            for (const keyframe of animator.keyframes || []) {
                if (keyframe.channel !== "timeline") continue;
                const point = (keyframe.data_points || [])[0];
                const script = point && String(point.script || "").trim();
                if (!script) continue;
                events[timeKey(Number(keyframe.time || 0))] = script;
            }
        }
        if (Object.keys(events).length) timelines[animation.name] = events;
    }
    return timelines;
}

function restoreAuthoredKeys(document, model) {
    let restored = 0;
    for (const animation of model.animations || []) {
        const target = document.animations[animation.name];
        if (!target) continue;
        target.bones = target.bones || {};
        for (const animator of Object.values(animation.animators || {})) {
            if (!animator || animator.type !== "bone" || !animator.name) {
                continue;
            }
            const targetChannels = target.bones[animator.name]
                = target.bones[animator.name] || {};
            for (const channelName of ["rotation", "position", "scale"]) {
                const frames = (animator.keyframes || [])
                    .filter(keyframe => keyframe.channel === channelName)
                    .sort((a, b) => Number(a.time || 0) - Number(b.time || 0));
                if (!frames.length) continue;
                let output = targetChannels[channelName];
                if (!output) {
                    output = targetChannels[channelName] = {};
                } else if (output.vector && frames.length > 1) {
                    output = targetChannels[channelName] = {};
                }
                if (frames.length === 1 && !Object.keys(output).length) {
                    const point = (frames[0].data_points || []).at(-1);
                    output.vector = [
                        Number(point.x || 0),
                        Number(point.y || 0),
                        Number(point.z || 0),
                    ];
                    continue;
                }
                if (output.vector) continue;
                const keys = Object.keys(output)
                    .filter(key => key !== "vector")
                    .map(key => [Number(key), key])
                    .filter(entry => Number.isFinite(entry[0]));
                for (const frame of frames) {
                    const time = Number(frame.time || 0);
                    const existing = keys.find(entry =>
                        Math.abs(entry[0] - time) <= 0.0006);
                    if (existing) continue;
                    const points = frame.data_points || [];
                    if (!points.length) continue;
                    const vector = point => [
                        Number(point.x || 0),
                        Number(point.y || 0),
                        Number(point.z || 0),
                    ];
                    const value = points.length > 1
                        ? {
                            pre: vector(points[0]),
                            post: vector(points.at(-1)),
                        }
                        : vector(points.at(-1));
                    const key = timeKey(time);
                    output[key] = value;
                    keys.push([time, key]);
                    restored++;
                }
            }
        }
    }
    return restored;
}

function clone(value) {
    return JSON.parse(JSON.stringify(value));
}

function convertFallbackVector(vector, channelName) {
    const converted = vector.slice(0, 3).map(value => Number(value || 0));
    if (channelName === "rotation") {
        converted[0] = -converted[0];
        converted[1] = -converted[1];
    } else if (channelName === "position") {
        converted[0] = -converted[0];
    }
    return converted;
}

function convertFallbackChannel(channel, channelName) {
    for (const key of Object.keys(channel || {})) {
        const value = channel[key];
        if (key === "vector" && Array.isArray(value)) {
            channel[key] = convertFallbackVector(value, channelName);
        } else if (value && Array.isArray(value.vector)) {
            value.vector = convertFallbackVector(
                value.vector, channelName);
        } else if (value && Array.isArray(value.pre)
                && Array.isArray(value.post)) {
            value.pre = convertFallbackVector(value.pre, channelName);
            value.post = convertFallbackVector(value.post, channelName);
        }
    }
}

function convertFallbackAxes(document) {
    for (const animation of Object.values(document.animations || {})) {
        for (const bone of Object.values(animation.bones || {})) {
            convertFallbackChannel(bone.rotation, "rotation");
            convertFallbackChannel(bone.position, "position");
        }
    }
}

function bakeSteps(document, model) {
    const steps = sourceSteps(model);
    let added = 0;
    for (const animation of Object.values(document.animations || {})) {
        for (const [boneName, channels] of Object.entries(animation.bones || {})) {
            for (const [channelName, keys] of Object.entries(channels || {})) {
                if (!keys || typeof keys !== "object" || Array.isArray(keys)
                        || "vector" in keys) {
                    continue;
                }
                const target = steps.get(boneName + "\u0000" + channelName);
                if (!target) continue;
                const entries = Object.entries(keys)
                    .map(([key, value]) => [Number(key), key, value])
                    .filter(entry => Number.isFinite(entry[0]))
                    .sort((a, b) => a[0] - b[0]);
                const times = entries.map(entry => entry[0]);
                const inserts = [];
                for (const [time, _key, value] of entries) {
                    if (!target.has(Number(time.toFixed(4)))) continue;
                    const next = times.find(candidate => candidate > time + 1e-9);
                    if (next === undefined) continue;
                    const hold = Number((next - 1e-4).toFixed(4));
                    if (hold <= time || times.some(candidate =>
                            Math.abs(candidate - hold) < 1e-9)) {
                        continue;
                    }
                    let held = clone(value);
                    if (held && typeof held === "object"
                            && Object.prototype.hasOwnProperty.call(held, "post")) {
                        const post = clone(held.post);
                        held = { pre: post, post: clone(post) };
                    }
                    inserts.push([hold, timeKey(hold), held]);
                }
                if (!inserts.length) continue;
                const merged = entries.concat(inserts)
                    .sort((a, b) => a[0] - b[0]);
                for (const key of Object.keys(keys)) delete keys[key];
                for (const entry of merged) keys[entry[1]] = entry[2];
                added += inserts.length;
            }
        }
    }
    return added;
}

function animationContent() {
    for (const entry of globalThis.__BB_EXPORTS) {
        if (!entry || !entry.content) continue;
        const content = typeof entry.content === "string"
            ? entry.content
            : JSON.stringify(entry.content);
        try {
            const parsed = JSON.parse(content);
            if (parsed && parsed.animations) return parsed;
        } catch (e) { /* try the next export */ }
    }
    if (typeof AnimationItem !== "undefined" && AnimationItem.all
            && AnimationItem.all.length) {
        const animations = {};
        for (const animation of AnimationItem.all) {
            animations[animation.name] = animation.compileBedrockAnimation();
        }
        return { format_version: "1.8.0", animations };
    }
    return null;
}

const animationDocument = animationContent();
if (!animationDocument) {
    throw new Error("GeckoLib exporter returned no animation document: "
        + JSON.stringify(log));
}
animationDocument.format_version = "1.8.0";
const restoredKeys = restoreAuthoredKeys(
    animationDocument, job.modelJson);
const stepKeys = bakeSteps(animationDocument, job.modelJson);
if (String(geckoStatus).startsWith("unavailable")) {
    // compileBedrockAnimation emits Blockbench coordinates. The runtime rig
    // uses X-mirrored geometry, whose rotations convert as (-X, -Y, Z) and
    // positions as (-X, Y, Z).
    convertFallbackAxes(animationDocument);
}
const timelines = sourceTimelines(job.modelJson);
for (const [name, events] of Object.entries(timelines)) {
    if (animationDocument.animations[name]) {
        animationDocument.animations[name].timeline = events;
    }
}
const atk6 = animationDocument.animations.GS_ATK_6;
if (atk6 && atk6.bones && atk6.bones.body && atk6.bones.body.rotation) {
    delete atk6.bones.body.rotation["0.3749"];
}

return JSON.stringify({
    animation_document: JSON.stringify(animationDocument),
    animations: Object.keys(animationDocument.animations || {}),
    restored_authored_keys: restoredKeys,
    step_holds_added: stepKeys,
    timelines,
    exports: globalThis.__BB_EXPORTS.map(entry => ({
        name: entry.name,
        type: entry.type,
        bytes: entry.content
            ? (typeof entry.content === "string"
                ? entry.content.length
                : JSON.stringify(entry.content).length)
            : -1,
    })),
    format: Project.format && Project.format.id,
    format_error: formatError,
    gecko_status: geckoStatus,
    log,
});
