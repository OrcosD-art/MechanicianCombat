param(
    [string]$Job = "D:\codex\mod\rebuild\work\thunder_hammer_20261203\gecko_export_job.js",
    [string]$Output = "D:\codex\mod\rebuild\work\thunder_hammer_20261201\close_combat.animation.raw.json",
    [int]$Port = 9379,
    [string]$Exe = "D:\codex\mod\rebuild\bb5\Blockbench\Blockbench.exe",
    [string]$Profile = "D:\codex\mod\rebuild\bbprofile_bb4126"
)
$ErrorActionPreference = "Stop"

$process = Start-Process -FilePath $Exe -ArgumentList @(
    "--remote-debugging-port=$Port",
    "--no-sandbox",
    "--user-data-dir=$Profile"
) -WindowStyle Hidden -PassThru
try {
    $ready = $false
    for ($i = 0; $i -lt 45; $i++) {
        try {
            $pages = (Invoke-WebRequest "http://127.0.0.1:$Port/json/list" `
                -UseBasicParsing -TimeoutSec 3).Content | ConvertFrom-Json
            if ($pages | Where-Object {
                    $_.type -eq "page" -and $_.webSocketDebuggerUrl
                }) {
                $ready = $true
                break
            }
        } catch {
        }
        Start-Sleep -Seconds 2
    }
    if (-not $ready) {
        throw "Blockbench CDP port $Port did not become ready."
    }
    Start-Sleep -Seconds 7
    & powershell.exe -NoProfile -ExecutionPolicy Bypass `
        -File "D:\codex\mod\rebuild\tools\cdp.ps1" --port $Port --file $Job |
        Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to load Thunder Hammer project."
    }
    $raw = & powershell.exe -NoProfile -ExecutionPolicy Bypass `
        -File "D:\codex\mod\rebuild\tools\cdp.ps1" --port $Port `
        --file "D:\codex\mod\rebuild\tools\bb_export_builtin.js"
    if ($LASTEXITCODE -ne 0) {
        throw "Built-in animation export failed."
    }
    $result = ($raw | Out-String) | ConvertFrom-Json
    if (-not $result.animation_document) {
        throw "Built-in exporter returned no animation_document."
    }
    [IO.File]::WriteAllText(
        $Output,
        [string]$result.animation_document,
        (New-Object Text.UTF8Encoding($false)))
    Write-Output "Raw animation: $Output"
} finally {
    taskkill /PID $process.Id /T /F 2>&1 | Out-Null
}
