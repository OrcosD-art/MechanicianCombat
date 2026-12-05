param(
    [string]$OfficialGeo = "D:\codex\mod\rebuild\work\war_banner_backpack_export_20261204\official.geo.json"
)

$ErrorActionPreference = "Stop"
$source = Get-Content -Raw -Encoding UTF8 $OfficialGeo | ConvertFrom-Json
$roots = @(
    "D:\codex\mod\rebuild\mod\src\main\resources",
    "D:\codex\mod\rebuild\neoforge-port\src\main\resources"
)

function Round5([object]$value) {
    return [Math]::Round([double]$value, 5)
}

function Clone-Json([object]$value) {
    return $value | ConvertTo-Json -Depth 100 -Compress | ConvertFrom-Json
}

function Transform-Array([object]$value, [double[]]$translation) {
    if ($null -eq $value) {
        return $null
    }
    return @(
        (Round5 ([double]$value[0] + $translation[0])),
        (Round5 ([double]$value[1] + $translation[1])),
        (Round5 ([double]$value[2] + $translation[2]))
    )
}

function Transform-Cube([object]$cube, [double[]]$translation) {
    $copy = Clone-Json $cube
    $copy.origin = Transform-Array $copy.origin $translation
    if ($null -ne $copy.pivot) {
        $copy.pivot = Transform-Array $copy.pivot $translation
    }
    return $copy
}

function Build-Geometry([double[]]$translation, [int[]]$rootPivot) {
    $backCubes = @()
    $detailCubes = @()
    foreach ($bone in $source.'minecraft:geometry'[0].bones) {
        foreach ($cube in $bone.cubes) {
            $copy = Transform-Cube $cube $translation
            if ($bone.name -eq "combat_backpack") {
                $backCubes += $copy
            } else {
                $detailCubes += $copy
            }
        }
    }
    return [ordered]@{
        format_version = "1.12.0"
        "minecraft:geometry" = @([ordered]@{
            description = [ordered]@{
                identifier = "geometry.unknown"
                texture_width = 48
                texture_height = 48
                visible_bounds_width = 3
                visible_bounds_height = 3.5
                visible_bounds_offset = @(0, 1.25, 0)
            }
            bones = @(
                [ordered]@{
                    name = "combat_backpack"
                    pivot = $rootPivot
                    cubes = $backCubes
                },
                [ordered]@{
                    name = "details"
                    parent = "combat_backpack"
                    pivot = @(0, 0, 0)
                    cubes = $detailCubes
                }
            )
        })
    }
}

$standalone = Build-Geometry @(-4, -24, -2) @(0, 0, 0)
$rig = Build-Geometry @(0, -12, 0) @(0, 0, 4)
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($root in $roots) {
    $dir = Join-Path $root "assets\mechaniciancombat\geo\entity"
    foreach ($item in @(
        @{ Name = "war_banner_backpack.geo.json"; Value = $standalone },
        @{ Name = "war_banner_backpack_rig.geo.json"; Value = $rig }
    )) {
        $path = Join-Path $dir $item.Name
        [IO.File]::WriteAllText(
            $path,
            ($item.Value | ConvertTo-Json -Depth 100 -Compress),
            $utf8)
        Write-Output $path
    }
}
