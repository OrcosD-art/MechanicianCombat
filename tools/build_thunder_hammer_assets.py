"""Build deterministic Thunder Hammer assets from the authored Blockbench files.

The Blockbench project reports a 16x16 model texture even though the main atlas
is 48x48. The headless GeckoLib exporter also drops face UVs in this setup, so
geometry is converted directly from the .bbmodel. The animation document comes
from Blockbench's built-in Bedrock exporter and is post-processed so stepped
effect keys survive GeckoLib playback.
"""

from __future__ import annotations

import copy
import json
import shutil
from pathlib import Path

import gen_geckolib_mech as mech


REBUILD = Path(r"D:\codex\mod\rebuild")
SOURCE = Path(r"D:\Download\USER\work\AModel\机械师装备\锤")
PROJECT = SOURCE / "战锤.bbmodel"
RAW_ANIMATION = (
    REBUILD / "work" / "thunder_hammer_20261201"
    / "close_combat.animation.raw.json"
)
ITEM_SOURCE = SOURCE / "战锤物品 - Converted.json"
MAIN_TEXTURE = SOURCE / "战锤.png"
EFFECT_TEXTURE = SOURCE / "sword_effect_3_d.png"
REFERENCE_GEO = (
    REBUILD / "mod" / "src" / "main" / "resources" / "assets"
    / "mechaniciancombat" / "geo" / "entity" / "kinetic_sword_rig.geo.json"
)
OUTPUT = REBUILD / "work" / "thunder_hammer_generated"
ROOTS = (
    REBUILD / "mod" / "src" / "main" / "resources",
    REBUILD / "neoforge-port" / "src" / "main" / "resources",
)

TEXTURE_WIDTH = 48
TEXTURE_HEIGHT = 48
IDENTIFIER = "geometry.mechaniciancombat.thunder_hammer_rig"
BODY_BONES = {
    "body", "chest", "head", "arm_left", "arm_right",
    "leg_left", "leg_right",
}
WEAPON_GROUPS = {
    "body", "chest", "Great_hammer", "rotate_effect",
    "effect_step_1", "effect_step_2", "effect_step_3",
    "effect_step_4", "effect_step_5", "bone", "bone2", "bone3",
    "head", "arm_left", "arm_right", "leg_right", "leg_left",
}


def number(value: float):
    value = round(float(value), 8)
    return int(value) if value.is_integer() else value


def mirrored_point(values) -> list:
    x, y, z = (float(value) for value in values)
    return [number(-x), number(y), number(z)]


def mirrored_rotation(values) -> list | None:
    if not values:
        return None
    result = [
        number(-float(values[0])),
        number(float(values[1])),
        number(float(values[2])),
    ]
    return result if any(result) else None


def convert_cube(element: dict) -> dict:
    source_from = [float(value) for value in element["from"]]
    source_to = [float(value) for value in element["to"]]
    cube = {
        "origin": [
            number(-source_to[0]),
            number(source_from[1]),
            number(source_from[2]),
        ],
        "size": [
            number(abs(source_to[0] - source_from[0])),
            number(abs(source_to[1] - source_from[1])),
            number(abs(source_to[2] - source_from[2])),
        ],
    }
    if element.get("origin") is not None:
        cube["pivot"] = mirrored_point(element["origin"])
    rotation = mirrored_rotation(element.get("rotation"))
    if rotation:
        cube["rotation"] = rotation

    uv = {}
    for face_name, source_face in element.get("faces", {}).items():
        if source_face.get("texture") != 1:
            continue
        x1, y1, x2, y2 = (
            float(value) for value in source_face["uv"]
        )
        converted = {
            "uv": [number(x1), number(y1)],
            "uv_size": [number(x2 - x1), number(y2 - y1)],
        }
        if source_face.get("rotation"):
            converted["uv_rotation"] = int(source_face["rotation"])
        uv[face_name] = converted
    if uv:
        cube["uv"] = uv
    return cube


def body_bones() -> dict[str, dict]:
    source = json.loads(REFERENCE_GEO.read_text(encoding="utf-8"))
    bones = source["minecraft:geometry"][0]["bones"]
    return {
        bone["name"]: copy.deepcopy(bone)
        for bone in bones if bone["name"] in BODY_BONES
    }


def convert_geometry(project: dict) -> dict:
    elements = {
        element["uuid"]: element for element in project.get("elements", [])
    }
    player_bones = body_bones()
    bones: list[dict] = []
    visited: set[str] = set()

    def add_group(group: dict, parent: str | None = None) -> None:
        name = group["name"]
        if name not in WEAPON_GROUPS:
            return
        visited.add(name)
        if name in player_bones:
            bones.append(copy.deepcopy(player_bones[name]))
        else:
            bone = {"name": name}
            if parent is not None:
                bone["parent"] = parent
            bone["pivot"] = mirrored_point(group["origin"])
            rotation = mirrored_rotation(group.get("rotation"))
            if rotation:
                bone["rotation"] = rotation
            cubes = []
            for child in group.get("children", []):
                if isinstance(child, str):
                    element = elements.get(child)
                    if element is not None and element.get("type") == "cube":
                        cube = convert_cube(element)
                        if cube.get("uv"):
                            cubes.append(cube)
                    continue
                if child.get("type") == "locator":
                    if child.get("name") == "effects":
                        visited.add("effects")
                        bones.append({
                            "name": "effects",
                            "parent": name,
                            "pivot": mirrored_point(child["position"]),
                        })
                    continue
                add_group(child, name)
            if cubes:
                bone["cubes"] = cubes
            bones.append(bone)

        for child in group.get("children", []):
            if isinstance(child, dict):
                add_group(child, name)

    for root in project.get("outliner", []):
        if isinstance(root, dict):
            add_group(root)

    missing = (WEAPON_GROUPS | {"effects"}) - visited
    if missing:
        raise RuntimeError(f"Missing Thunder Hammer bones: {sorted(missing)}")

    return {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "description": {
                "identifier": IDENTIFIER,
                "texture_width": TEXTURE_WIDTH,
                "texture_height": TEXTURE_HEIGHT,
                "visible_bounds_width": 6,
                "visible_bounds_height": 5,
                "visible_bounds_offset": [0, 0.5, 0],
            },
            "bones": bones,
        }],
    }


def convert_animations(project: dict) -> dict:
    document = json.loads(RAW_ANIMATION.read_text(encoding="utf-8"))
    animations = document.get("animations") or {}
    expected = {
        animation["name"] for animation in project.get("animations", [])
    }
    missing = expected - set(animations)
    if missing:
        raise RuntimeError(f"Animation export missing clips: {sorted(missing)}")
    for animation in animations.values():
        timeline = animation.get("timeline")
        if isinstance(timeline, dict):
            animation["timeline"] = {
                key: str(value).rstrip(";")
                for key, value in timeline.items()
            }
    mech.bake_step_keyframes(document, project)
    return document


def convert_item() -> dict:
    item = json.loads(ITEM_SOURCE.read_text(encoding="utf-8"))
    item.pop("credit", None)
    item.pop("groups", None)
    item.pop("format_version", None)
    item["textures"] = {"1": "mechaniciancombat:item/thunder_hammer"}
    return item


def dump(path: Path, value) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        json.dumps(value, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )


def deploy(outputs: dict[str, Path]) -> None:
    for root in ROOTS:
        assets = root / "assets" / "mechaniciancombat"
        targets = {
            "geo": assets / "geo" / "entity"
            / "thunder_hammer_rig.geo.json",
            "animation": assets / "animations" / "entity"
            / "thunder_hammer_rig.animation.json",
            "main_texture": assets / "textures" / "entity"
            / "thunder_hammer.png",
            "effect_texture": assets / "textures" / "entity"
            / "thunder_hammer_effect.png",
            "item_texture": assets / "textures" / "item"
            / "thunder_hammer.png",
            "item_model": assets / "models" / "item"
            / "thunder_hammer.json",
        }
        for key, target in targets.items():
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(outputs[key], target)


def main() -> None:
    project = json.loads(PROJECT.read_text(encoding="utf-8"))
    geometry = convert_geometry(project)
    animation = convert_animations(project)
    item = convert_item()
    OUTPUT.mkdir(parents=True, exist_ok=True)
    outputs = {
        "geo": OUTPUT / "thunder_hammer_rig.geo.json",
        "animation": OUTPUT / "thunder_hammer_rig.animation.json",
        "main_texture": OUTPUT / "thunder_hammer.png",
        "effect_texture": OUTPUT / "thunder_hammer_effect.png",
        "item_texture": OUTPUT / "thunder_hammer_item.png",
        "item_model": OUTPUT / "thunder_hammer.item.json",
    }
    dump(outputs["geo"], geometry)
    dump(outputs["animation"], animation)
    dump(outputs["item_model"], item)
    shutil.copyfile(MAIN_TEXTURE, outputs["main_texture"])
    shutil.copyfile(EFFECT_TEXTURE, outputs["effect_texture"])
    shutil.copyfile(MAIN_TEXTURE, outputs["item_texture"])
    deploy(outputs)

    bones = geometry["minecraft:geometry"][0]["bones"]
    clips = animation["animations"]
    print(
        f"Thunder Hammer: {len(bones)} bones, {len(clips)} animations, "
        f"texture={TEXTURE_WIDTH}x{TEXTURE_HEIGHT}, "
        f"effect={EFFECT_TEXTURE.name}"
    )
    print("Basic attacks:", ", ".join(sorted(
        name for name in clips if name.startswith("GH_ATK_")
    )))


if __name__ == "__main__":
    main()
