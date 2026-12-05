param(
    [Parameter(Mandatory = $true)][string]$Source,
    [string[]]$Targets = @(
        "D:\codex\mod\rebuild\mod\src\main\resources\assets\mechaniciancombat\animations\entity\kinetic_sword_rig.animation.json",
        "D:\codex\mod\rebuild\neoforge-port\src\main\resources\assets\mechaniciancombat\animations\entity\kinetic_sword_rig.animation.json"
    ),
    [int]$Port = 9336,
    [string]$Output,
    [switch]$SyncTextures,
    [string]$BackupTag = "latest"
)

$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [Text.Encoding]::UTF8
$utf8 = New-Object Text.UTF8Encoding($false)
$powershell = "C:\Windows\System32\WindowsPowerShell\v1.0\powershell.exe"
$rebuild = "D:\codex\mod\rebuild"
$work = Join-Path $rebuild "tmp\kinetic-sword-animation-sync"
New-Item -ItemType Directory -Force -Path $work | Out-Null

$model = [IO.File]::ReadAllText($Source, [Text.Encoding]::UTF8) |
        ConvertFrom-Json
$job = [ordered]@{
    name = "KineticSwordAnimation"
    modelJson = $model
    skinUv = @{}
}
$jobPath = Join-Path $work "job.js"
[IO.File]::WriteAllText(
    $jobPath,
    "globalThis.__BB_JOB = " +
        ($job | ConvertTo-Json -Depth 100 -Compress) +
        ";`nreturn 1;",
    $utf8)

& $powershell -NoProfile -ExecutionPolicy Bypass -File `
        (Join-Path $rebuild "tools\cdp.ps1") `
        --port $Port --file $jobPath | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw "Failed to load kinetic sword source into Blockbench"
}

$raw = & $powershell -NoProfile -ExecutionPolicy Bypass -File `
        (Join-Path $rebuild "tools\cdp.ps1") `
        --port $Port --file `
        (Join-Path $rebuild "tools\export_kinetic_sword_animation.js")
if ($LASTEXITCODE -ne 0) {
    throw "Blockbench animation export failed"
}
$info = ($raw -join "`n") | ConvertFrom-Json
if ([string]::IsNullOrWhiteSpace([string]$info.animation_document)) {
    throw "Blockbench returned an empty animation document"
}

$temporary = Join-Path $work "kinetic_sword_rig.animation.json"
[IO.File]::WriteAllText(
    $temporary,
    [string]$info.animation_document,
    $utf8)

if (-not [string]::IsNullOrWhiteSpace($Output)) {
    New-Item -ItemType Directory -Force -Path (Split-Path $Output -Parent) |
            Out-Null
    Copy-Item -LiteralPath $temporary -Destination $Output -Force
    Write-Output "Wrote preview: $Output"
} else {
    $backup = Join-Path $rebuild `
            "tmp\kinetic-sword-animation-$BackupTag"
    New-Item -ItemType Directory -Force -Path $backup | Out-Null
    foreach ($target in $Targets) {
        if (-not (Test-Path -LiteralPath $target)) {
            throw "Animation target not found: $target"
        }
        $suffix = if ($target -match "neoforge") { "neoforge" } else { "fabric" }
        Copy-Item -LiteralPath $target -Destination `
                (Join-Path $backup "$suffix-$(Split-Path $target -Leaf)") `
                -Force
        New-Item -ItemType Directory -Force -Path (Split-Path $target -Parent) |
                Out-Null
        Copy-Item -LiteralPath $temporary -Destination $target -Force
        Write-Output "Updated: $target"
    }
}

if ($SyncTextures -and [string]::IsNullOrWhiteSpace($Output)) {
    $textureBackup = Join-Path $rebuild `
            "tmp\kinetic-sword-textures-$BackupTag"
    New-Item -ItemType Directory -Force -Path $textureBackup | Out-Null
    $textureSources = [ordered]@{
        "GS_ATK_1.png" = "kinetic_sword_effect_1.png"
        "GS_ATK_2.png" = "kinetic_sword_effect_2.png"
    }
    foreach ($target in $Targets) {
        $assetRoot = Split-Path (Split-Path `
                (Split-Path $target -Parent) -Parent) -Parent
        $textureDir = Join-Path $assetRoot "textures\entity"
        foreach ($sourceName in $textureSources.Keys) {
            $texture = $model.textures |
                    Where-Object { $_.name -eq $sourceName } |
                    Select-Object -First 1
            if ($null -eq $texture -or
                    $texture.source -notmatch
                            '^data:image/png;base64,') {
                throw "Embedded texture not found: $sourceName"
            }
            $bytes = [Convert]::FromBase64String(
                    ($texture.source -replace
                            '^data:image/png;base64,', ''))
            $targetTexture = Join-Path $textureDir `
                    $textureSources[$sourceName]
            if (-not (Test-Path -LiteralPath $targetTexture)) {
                throw "Texture target not found: $targetTexture"
            }
            $suffix = if ($target -match "neoforge") {
                "neoforge"
            } else {
                "fabric"
            }
            $backupTexture = Join-Path $textureBackup `
                    ("$suffix-" + $textureSources[$sourceName])
            Copy-Item -LiteralPath $targetTexture `
                    -Destination $backupTexture -Force
            [IO.File]::WriteAllBytes($targetTexture, $bytes)
            Write-Output "Updated texture: $targetTexture"
        }
    }
}

Write-Output ("Animations: {0}" -f $info.animations.Count)
Write-Output ("Restored authored keys: {0}" -f $info.restored_authored_keys)
Write-Output ("Step holds added: {0}" -f $info.step_holds_added)
Write-Output ("Timeline clips: {0}" -f $info.timelines.PSObject.Properties.Count)
Write-Output ("GeckoLib: {0}" -f $info.gecko_status)
Write-Output ("Export log: {0}" -f ($info.log -join "; "))
Get-FileHash -LiteralPath $temporary -Algorithm SHA256 |
        Select-Object Path,Hash
