param(
    [Parameter(Mandatory = $true)][string]$Source,
    [Parameter(Mandatory = $true)][string]$OutputDir,
    [string]$Prefix = "expand"
)

$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing
New-Item -ItemType Directory -Path $OutputDir -Force | Out-Null
$image = [Drawing.Image]::FromFile((Resolve-Path -LiteralPath $Source).Path)
try {
    $dimension = [Drawing.Imaging.FrameDimension]::new(
        $image.FrameDimensionsList[0])
    $count = $image.GetFrameCount($dimension)
    for ($index = 0; $index -lt $count; $index++) {
        $image.SelectActiveFrame($dimension, $index) | Out-Null
        $frame = [Drawing.Bitmap]::new(
            $image.Width, $image.Height,
            [Drawing.Imaging.PixelFormat]::Format32bppArgb)
        try {
            $graphics = [Drawing.Graphics]::FromImage($frame)
            try {
                $graphics.DrawImage($image, 0, 0, $image.Width,
                    $image.Height)
            } finally {
                $graphics.Dispose()
            }
            $path = Join-Path $OutputDir ($Prefix + "_" + $index + ".png")
            $frame.Save($path, [Drawing.Imaging.ImageFormat]::Png)
            Write-Output $path
        } finally {
            $frame.Dispose()
        }
    }
} finally {
    $image.Dispose()
}
