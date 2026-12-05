"""Export the Thunder Hammer player rig and its supplied Java item model."""

import base64
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import gen_geckolib_mech as mech
import gen_geckolib_official as base


REBUILD = r"D:\codex\mod\rebuild"
TOOLS = os.path.join(REBUILD, "tools")
SOURCE = r"D:\Download\USER\work\AModel\机械师装备\锤"
OUT = os.path.join(REBUILD, "work", "thunder_hammer_generated")
RAW_ANIMATION_OUT = os.path.join(
    REBUILD, "work", "thunder_hammer_20261201",
    "close_combat.animation.raw.json")
RIG = os.path.join(SOURCE, "战锤.bbmodel")
ITEM = os.path.join(SOURCE, "战锤物品 - Converted.json")
MAIN_TEXTURE = os.path.join(SOURCE, "战锤.png")
EFFECT_TEXTURE = os.path.join(SOURCE, "sword_effect_3_d.png")


def timeline_events(model):
    timelines = {}
    for animation in model.get("animations", []):
        events = {}
        for animator in animation.get("animators", {}).values():
            if not isinstance(animator, dict) or animator.get("type") != "effect":
                continue
            for keyframe in animator.get("keyframes", []):
                if keyframe.get("channel") != "timeline":
                    continue
                points = keyframe.get("data_points") or []
                script = str(points[0].get("script") or "").strip() if points else ""
                if not script:
                    continue
                key = ("%.5f" % float(keyframe.get("time") or 0.0)).rstrip("0").rstrip(".")
                events[key] = script.rstrip(";")
        if events:
            timelines[animation.get("name")] = events
    return timelines


def main():
    os.makedirs(OUT, exist_ok=True)
    model = json.load(open(RIG, encoding="utf-8"))
    mech.ensure_geckolib()
    job = os.path.join(OUT, "job.js")
    with open(job, "w", encoding="utf-8") as handle:
        handle.write("globalThis.__BB_JOB = " + json.dumps({
            "name": "ThunderHammer",
            "modelJson": model,
            "skinUv": base.skin_table(),
        }, ensure_ascii=False, separators=(",", ":")) + ";\nreturn 1;")
    mech.cdp(job)
    raw = mech.cdp(os.path.join(TOOLS, "bb_export_geckolib.js")).strip()
    info = json.loads(raw)
    geo_content = None
    animation_content = None
    for entry in info.get("exports", []):
        content = entry.get("content")
        if not content:
            continue
        name = (entry.get("name") or "").lower()
        if geo_content is None and (name.endswith(".geo") or "geo" in name):
            geo_content = content
        if animation_content is None and "animation" in name:
            animation_content = content
    if geo_content is None:
        raise RuntimeError("GeckoLib exporter returned no geometry")

    texture = open(MAIN_TEXTURE, "rb").read()
    width, height = mech.png_dims(texture)
    geo_content, fixed, overflow = base.force_texture_size(
        geo_content, width, height)
    geo = json.loads(geo_content)
    geo["format_version"] = "1.12.0"
    geometry = geo["minecraft:geometry"][0]
    geometry["description"]["identifier"] = \
        "geometry.mechaniciancombat.thunder_hammer_rig"
    with open(os.path.join(OUT, "thunder_hammer_rig.geo.json"),
              "w", encoding="utf-8") as handle:
        handle.write(json.dumps(geo, ensure_ascii=False))

    if animation_content is None:
        builtin = json.loads(mech.cdp(
            os.path.join(TOOLS, "bb_export_builtin.js")).strip())
        animation_content = builtin["animation_document"]
    os.makedirs(os.path.dirname(RAW_ANIMATION_OUT), exist_ok=True)
    with open(RAW_ANIMATION_OUT, "w", encoding="utf-8") as handle:
        handle.write(animation_content)
    animations = json.loads(animation_content)
    mech.bake_step_keyframes(animations, model)
    timelines = timeline_events(model)
    for name, events in timelines.items():
        if name in animations.get("animations", {}):
            animations["animations"][name]["timeline"] = events
    with open(os.path.join(OUT, "thunder_hammer_rig.animation.json"),
              "w", encoding="utf-8") as handle:
        handle.write(json.dumps(animations, ensure_ascii=False))

    with open(os.path.join(OUT, "thunder_hammer.png"), "wb") as handle:
        handle.write(texture)
    with open(os.path.join(OUT, "thunder_hammer_effect.png"), "wb") as handle:
        handle.write(open(EFFECT_TEXTURE, "rb").read())

    item = json.load(open(ITEM, encoding="utf-8"))
    item.pop("credit", None)
    item.pop("groups", None)
    item["textures"] = {"1": "mechaniciancombat:item/thunder_hammer"}
    with open(os.path.join(OUT, "thunder_hammer.item.json"),
              "w", encoding="utf-8") as handle:
        handle.write(json.dumps(item, ensure_ascii=False,
                                separators=(",", ":")))

    print("texture_size", width, height, "fixed", fixed,
          "overflow", len(overflow))
    print("animations", len(animations.get("animations", {})))
    print("exports", [(e.get("name"), e.get("bytes"))
                      for e in info.get("exports", [])])


if __name__ == "__main__":
    main()
