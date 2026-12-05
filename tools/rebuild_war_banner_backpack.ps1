$ErrorActionPreference = "Stop"

$sourcePath = (
    Get-ChildItem -Path (
        "D:\Download\USER\work\AModel\*\*\combat_backpack\*\*.bbmodel"
    ) |
        Where-Object { $_.Length -eq 8344 } |
        Select-Object -First 1
).FullName
$roots = @(
    "D:\codex\mod\rebuild\mod\src\main\resources",
    "D:\codex\mod\rebuild\neoforge-port\src\main\resources"
)
$source = Get-Content -Raw -Encoding UTF8 $sourcePath | ConvertFrom-Json

function Round5([object]$value) {
    return [Math]::Round([double]$value, 5)
}

function Transform-Point([object]$point, [double[]]$translation) {
    return @(
        (Round5 ([double]$point[0] + $translation[0])),
        (Round5 ([double]$point[1] + $translation[1])),
        (Round5 ([double]$point[2] + $translation[2]))
    )
}

function Source-UV([object]$element) {
    $uv = [ordered]@{}
    foreach ($faceProperty in $element.faces.PSObject.Properties) {
        $face = $faceProperty.Value
        if ($null -eq $face.texture -or $null -eq $face.uv) {
            continue
        }
        $x1 = Round5 $face.uv[0]
        $y1 = Round5 $face.uv[1]
        $x2 = Round5 $face.uv[2]
        $y2 = Round5 $face.uv[3]
        $entry = [ordered]@{
            uv = @($x1, $y1)
            uv_size = @((Round5 ($x2 - $x1)), (Round5 ($y2 - $y1)))
        }
        if ($face.rotation) {
            $entry.uv_rotation = [int]$face.rotation
        }
        $uv[$faceProperty.Name] = $entry
    }
    return $uv
}

function Build-Geometry([double[]]$translation, [int[]]$rootPivot) {
    $bones = [System.Collections.Generic.List[object]]::new()
    $bones.Add([ordered]@{
        name = "combat_backpack"
        pivot = $rootPivot
    })
    foreach ($element in $source.elements) {
        if ($element.type -and $element.type -ne "cube") {
            continue
        }
        $fromKey = ((@($element.from) | ForEach-Object { Round5 $_ }) -join ",")
        if ($null -eq $names[$fromKey]) {
            throw "Unknown War Banner backpack cube at $fromKey"
        }
        $origin = Transform-Point $element.from $translation
        $target = Transform-Point $element.to $translation
        $bone = [ordered]@{
            name = $names[$fromKey]
            parent = "combat_backpack"
            pivot = Transform-Point $element.origin $translation
            cubes = @([ordered]@{
                origin = $origin
                size = @(
                    (Round5 ($target[0] - $origin[0])),
                    (Round5 ($target[1] - $origin[1])),
                    (Round5 ($target[2] - $origin[2]))
                )
                uv = Source-UV $element
            })
        }
        if ($element.rotation) {
            $bone.rotation = @($element.rotation | ForEach-Object {
                Round5 $_
            })
        }
        $bones.Add($bone)
    }
    return [ordered]@{
        format_version = "1.12.0"
        "minecraft:geometry" = @([ordered]@{
            bones = $bones
            description = [ordered]@{
                visible_bounds_offset = @(0, 1.25, 0)
                texture_height = 48
                visible_bounds_width = 3
                identifier = "geometry.unknown"
                texture_width = 48
                visible_bounds_height = 3.5
            }
        })
    }
}

$names = @{
    "-4,16,2" = "back"
    "-4,22,3" = "piece_1"
    "-4,23.70711,4.70611" = "piece_2"
    "-1.5,15,2.5" = "piece_3"
    "4.5,20.5,1.41421" = "piece_4"
    "-7.5,20.5,1.41421" = "piece_5"
    "-1,16,3" = "piece_6"
}

$standalone = Build-Geometry @(-4, -24, -2) @(0, 0, 0)
$rig = Build-Geometry @(0, -12, 0) @(0, 0, 4)
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($root in $roots) {
    $dir = Join-Path $root "assets\mechaniciancombat\geo\entity"
    New-Item -ItemType Directory -Path $dir -Force | Out-Null
    foreach ($item in @(
        @{ Name = "war_banner_backpack.geo.json"; Value = $standalone },
        @{ Name = "war_banner_backpack_rig.geo.json"; Value = $rig }
    )) {
        $path = Join-Path $dir $item.Name
        $json = $item.Value | ConvertTo-Json -Depth 100 -Compress
        [IO.File]::WriteAllText($path, $json, $utf8)
        Write-Output $path
    }
}
