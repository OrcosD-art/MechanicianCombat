param(
    [string]$Source = "D:\Download\USER\work\AModel\机械师装备\锤\战锤.bbmodel",
    [string]$Output = "D:\codex\mod\rebuild\work\thunder_hammer_generated\thunder_hammer_rig.animation.json"
)
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8

function Time-Key([object]$value) {
    $number = [Math]::Round([double]$value, 5)
    return $number.ToString("0.#####", [Globalization.CultureInfo]::InvariantCulture)
}

function Vector-Point([object]$point, [string]$channel) {
    $convert = {
        param($value)
        if ($null -eq $value) {
            return 0
        }
        if ($value -is [int] -or $value -is [long] -or
                $value -is [double] -or $value -is [single]) {
            return [double]$value
        }
        $parsed = 0.0
        if ([double]::TryParse(
                [string]$value,
                [Globalization.NumberStyles]::Float,
                [Globalization.CultureInfo]::InvariantCulture,
                [ref]$parsed)) {
            return $parsed
        }
        return [string]$value
    }
    $x = & $convert $point.x
    $y = & $convert $point.y
    $z = & $convert $point.z
    if ($channel -eq "rotation") {
        $x = if ($x -is [string]) { "-($x)" } else { -[double]$x }
        $y = if ($y -is [string]) { "-($y)" } else { -[double]$y }
    } elseif ($channel -eq "position") {
        $x = if ($x -is [string]) { "-($x)" } else { -[double]$x }
    }
    return @(
        $x,
        $y,
        $z
    )
}

$project = Get-Content -Raw -Encoding UTF8 $Source | ConvertFrom-Json
$animations = [ordered]@{}

foreach ($animation in $project.animations) {
    $boneTracks = [ordered]@{}
    $sounds = [ordered]@{}
    $particles = [ordered]@{}
    $timeline = [ordered]@{}

    foreach ($animator in $animation.animators.PSObject.Properties.Value) {
        if ($animator.type -eq "bone") {
            $channels = [ordered]@{}
            $grouped = $animator.keyframes |
                Where-Object { $_.channel -in @("rotation", "position", "scale") } |
                Group-Object channel
            foreach ($group in $grouped) {
                $frames = @($group.Group |
                    Sort-Object { [double]$_.time })
                if ($frames.Count -eq 0) {
                    continue
                }
                $values = @{}
                foreach ($frame in $frames) {
                    if (-not $frame.data_points -or $frame.data_points.Count -eq 0) {
                        continue
                    }
                    $values[(Time-Key $frame.time)] =
                        @{ vector = (Vector-Point $frame.data_points[0] $group.Name) }
                }
                for ($index = 0; $index -lt $frames.Count - 1; $index++) {
                    $frame = $frames[$index]
                    if ([string]$frame.interpolation -ne "step" -or
                            -not $frame.data_points -or
                            $frame.data_points.Count -eq 0) {
                        continue
                    }
                    $hold = [Math]::Round(
                        [double]$frames[$index + 1].time - 0.0001, 5)
                    if ($hold -le [double]$frame.time) {
                        continue
                    }
                    $values[(Time-Key $hold)] =
                        @{ vector = (Vector-Point $frame.data_points[0] $group.Name) }
                }
                $ordered = [ordered]@{}
                $values.GetEnumerator() |
                    Sort-Object { [double]$_.Key } |
                    ForEach-Object { $ordered[$_.Key] = $_.Value }
                $channels[$group.Name] = $ordered
            }
            if ($channels.Count -gt 0) {
                $boneTracks[$animator.name] = $channels
            }
            continue
        }

        foreach ($frame in $animation.animators.PSObject.Properties.Value |
                Where-Object { $_.type -eq "effect" } |
                ForEach-Object { $_.keyframes }) {
            if (-not $frame.data_points -or $frame.data_points.Count -eq 0) {
                continue
            }
            $event = $frame.data_points[0]
            $key = Time-Key $frame.time
            if ($frame.channel -eq "sound" -and $event.effect) {
                $sounds[$key] = [ordered]@{
                    effect = [string]$event.effect
                    locator = [string]$event.locator
                }
            } elseif ($frame.channel -eq "particle" -and $event.effect) {
                $particles[$key] = [ordered]@{
                    effect = [string]$event.effect
                    locator = [string]$event.locator
                }
            } elseif ($frame.channel -eq "timeline" -and $event.script) {
                $timeline[$key] = ([string]$event.script).TrimEnd(";")
            }
        }
    }

    $loop = if ([string]$animation.loop -eq "loop") {
        "loop"
    } else {
        "hold_on_last_frame"
    }
    $clip = [ordered]@{
        loop = $loop
        animation_length = [double]$animation.length
        bones = $boneTracks
    }
    if ($sounds.Count -gt 0) {
        $ordered = [ordered]@{}
        $sounds.GetEnumerator() |
            Sort-Object { [double]$_.Key } |
            ForEach-Object { $ordered[$_.Key] = $_.Value }
        $clip.sound_effects = $ordered
    }
    if ($particles.Count -gt 0) {
        $ordered = [ordered]@{}
        $particles.GetEnumerator() |
            Sort-Object { [double]$_.Key } |
            ForEach-Object { $ordered[$_.Key] = $_.Value }
        $clip.particle_effects = $ordered
    }
    if ($timeline.Count -gt 0) {
        $ordered = [ordered]@{}
        $timeline.GetEnumerator() |
            Sort-Object { [double]$_.Key } |
            ForEach-Object { $ordered[$_.Key] = $_.Value }
        $clip.timeline = $ordered
    }
    $animations[[string]$animation.name] = $clip
}

$document = [ordered]@{
    format_version = "1.8.0"
    animations = $animations
}
$targetDir = Split-Path -Parent $Output
New-Item -ItemType Directory -Path $targetDir -Force | Out-Null
$json = $document | ConvertTo-Json -Depth 100 -Compress
[IO.File]::WriteAllText(
    $Output, $json, (New-Object Text.UTF8Encoding($false)))
Write-Output (
    "Converted {0} animations to {1}" -f $animations.Count, $Output)
