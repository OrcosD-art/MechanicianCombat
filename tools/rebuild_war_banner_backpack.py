"""Rebuild the War Banner backpack geo directly from its Blockbench source."""

import json
from pathlib import Path


ROOT = Path(r"D:\codex\mod\rebuild")
SOURCE = Path(
    r"D:\Download\USER\work\AModel\机械师装备\背部装备"
    r"\combat_backpack\战旗\战旗背包.bbmodel"
)
RESOURCE_ROOTS = [
    ROOT / "mod" / "src" / "main" / "resources",
    ROOT / "neoforge-port" / "src" / "main" / "resources",
]

# Name the source cubes according to their authored role. Coordinates are
# matched exactly before the model-frame translation is applied.
CUBE_NAMES = {
    (-4.0, 16.0, 2.0): "back",
    (-4.0, 22.0, 3.0): "piece_1",
    (-4.0, 23.70711, 4.70611): "piece_2",
    (-1.5, 15.0, 2.5): "piece_3",
    (4.5, 20.5, 1.41421): "piece_4",
    (-7.5, 20.5, 1.41421): "piece_5",
    (-1.0, 16.0, 3.0): "piece_6",
}


def rounded(value):
    return round(float(value), 5)


def transformed(point, translation):
    return [
        rounded(float(point[0]) + translation[0]),
        rounded(float(point[1]) + translation[1]),
        rounded(float(point[2]) + translation[2]),
    ]


def source_uv(element):
    result = {}
    for face_name, face in element.get("faces", {}).items():
        if face.get("texture") is None or face.get("uv") is None:
            continue
        x1, y1, x2, y2 = (rounded(value) for value in face["uv"])
        converted = {
            "uv": [x1, y1],
            "uv_size": [rounded(x2 - x1), rounded(y2 - y1)],
        }
        if face.get("rotation"):
            converted["uv_rotation"] = int(face["rotation"])
        result[face_name] = converted
    return result


def build_geometry(source, translation, root_pivot):
    bones = [{"name": "combat_backpack", "pivot": root_pivot}]
    for element in source["elements"]:
        if element.get("type", "cube") != "cube":
            continue
        key = tuple(rounded(value) for value in element["from"])
        name = CUBE_NAMES.get(key)
        if name is None:
            raise RuntimeError(f"Unknown War Banner backpack cube at {key}")
        origin = transformed(element["from"], translation)
        target = transformed(element["to"], translation)
        bone = {
            "name": name,
            "parent": "combat_backpack",
            "pivot": transformed(element["origin"], translation),
            "cubes": [{
                "origin": origin,
                "size": [
                    rounded(target[0] - origin[0]),
                    rounded(target[1] - origin[1]),
                    rounded(target[2] - origin[2]),
                ],
                "uv": source_uv(element),
            }],
        }
        if element.get("rotation"):
            bone["rotation"] = [rounded(value) for value in element["rotation"]]
        bones.append(bone)
    return {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "bones": bones,
            "description": {
                "visible_bounds_offset": [0, 1.25, 0],
                "texture_height": 48,
                "visible_bounds_width": 3,
                "identifier": "geometry.unknown",
                "texture_width": 48,
                "visible_bounds_height": 3.5,
            },
        }],
    }


def write_json(path, document):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        json.dumps(document, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
    )
    print(path)


def main():
    source = json.loads(SOURCE.read_text(encoding="utf-8"))
    standalone = build_geometry(
        source,
        translation=(-4.0, -24.0, -2.0),
        root_pivot=[0, 0, 0],
    )
    rig = build_geometry(
        source,
        translation=(0.0, -12.0, 0.0),
        root_pivot=[0, 0, 4],
    )
    for resources in RESOURCE_ROOTS:
        geo_dir = resources / "assets" / "mechaniciancombat" / "geo" / "entity"
        write_json(geo_dir / "war_banner_backpack.geo.json", standalone)
        write_json(geo_dir / "war_banner_backpack_rig.geo.json", rig)


if __name__ == "__main__":
    main()
