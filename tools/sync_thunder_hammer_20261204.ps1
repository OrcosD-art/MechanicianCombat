param(
    [string]$Source = "D:\codex\mod\rebuild\work\thunder_hammer_update_20261204c\thunder_hammer_rig.animation.json"
)

$ErrorActionPreference = "Stop"
$sourceAnimations = (Get-Content -Raw -Encoding UTF8 $Source |
    ConvertFrom-Json).animations
$targets = @(
    "D:\codex\mod\rebuild\mod\src\main\resources\assets\mechaniciancombat\animations\entity\thunder_hammer_rig.animation.json",
    "D:\codex\mod\rebuild\neoforge-port\src\main\resources\assets\mechaniciancombat\animations\entity\thunder_hammer_rig.animation.json"
)
$leftHandChain = @(
    "chain_ready_hammer",
    "chain_run_ready_hammer",
    "chain_throw_hammer",
    "chain_drag_hammer",
    "chain_drag_sword_hammer"
)
$utf8 = New-Object System.Text.UTF8Encoding($false)

foreach ($target in $targets) {
    $document = Get-Content -Raw -Encoding UTF8 $target | ConvertFrom-Json
    foreach ($sourceAnimation in $sourceAnimations.PSObject.Properties) {
        $name = $sourceAnimation.Name
        if ($leftHandChain -contains $name) {
            continue
        }
        $current = $document.animations.PSObject.Properties[$name]
        if ($null -eq $current) {
            continue
        }
        $oldJson = $current.Value | ConvertTo-Json -Depth 100 -Compress
        $newJson = $sourceAnimation.Value |
            ConvertTo-Json -Depth 100 -Compress
        if ($oldJson -ne $newJson) {
            $current.Value = $sourceAnimation.Value
            Write-Output "  updated $name"
        }
    }
    foreach ($name in $leftHandChain) {
        $clip = $sourceAnimations.PSObject.Properties[$name].Value |
            ConvertTo-Json -Depth 100 -Compress | ConvertFrom-Json
        $leftArm = $sourceAnimations.PSObject.Properties[$name].Value.bones.arm_left
        $clip.bones = [ordered]@{ arm_left = $leftArm }
        $document.animations.PSObject.Properties[$name].Value = $clip
    }
    $json = $document | ConvertTo-Json -Depth 100 -Compress
    [IO.File]::WriteAllText($target, $json, $utf8)
    Write-Output $target
}
