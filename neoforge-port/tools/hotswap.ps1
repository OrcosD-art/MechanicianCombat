param(
    [ValidateSet("neoforge", "fabric")]
    [string]$Loader = "neoforge",
    [string]$DebugHost = "127.0.0.1",
    [int]$Port = 5005,
    [switch]$Full,
    [switch]$ForceAll,
    [string]$JavaHome = "C:\Program Files\Java\jdk-21"
)

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
if (Test-Path -LiteralPath (Join-Path $JavaHome "bin\javac.exe")) {
    $env:JAVA_HOME = $JavaHome
}

$task = if ($Loader -eq "fabric") { "hotswapFabric" } else { "hotswapNeoForge" }
$gradleArgs = @(
    $task,
    "-PhotswapHost=$DebugHost",
    "-PhotswapPort=$Port"
)
if ($Full) { $gradleArgs += "-PfullHotswap=true" }
if ($ForceAll) { $gradleArgs += "-PforceAll=true" }

$gradlew = Join-Path $repoRoot "gradlew.bat"
& $gradlew @gradleArgs
exit $LASTEXITCODE
