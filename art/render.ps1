# Renders art/scene.html into the app's image layers (transparent PNGs) with headless Edge.
# Each page renders in an oversized window and is cropped, so window chrome never clips the art.
$ErrorActionPreference = "Continue"
Add-Type -AssemblyName System.Drawing
$edge = "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe"
$src = (Resolve-Path "$PSScriptRoot\scene.html").Path -replace '\\', '/'
$out = (Resolve-Path "$PSScriptRoot\..\app\src\main\res\drawable-nodpi").Path
$profile = Join-Path $env:TEMP "tombstone-edge-render"

$layers = @{ back = @(1080, 2340); mono = @(1080, 2340); lit = @(1080, 2340); front = @(1080, 2340); monodead = @(1080, 2340); moon = @(600, 600) }
foreach ($l in $layers.Keys) {
    $png = Join-Path $out "scene_$l.png"
    $raw = Join-Path $env:TEMP "tombstone_raw_$l.png"
    if (Test-Path $raw) { Remove-Item $raw }
    & $edge --headless=new --disable-gpu --hide-scrollbars --user-data-dir="$profile" `
        --default-background-color=00000000 --force-device-scale-factor=1 `
        --window-size=1200,2500 --virtual-time-budget=3000 `
        --screenshot="$raw" "file:///$src`?l=$l" 2>$null | Out-Null
    $tries = 0
    while (-not (Test-Path $raw) -and $tries -lt 40) { Start-Sleep -Milliseconds 250; $tries++ }
    if (-not (Test-Path $raw)) { "FAILED scene_$l.png"; continue }

    $w = $layers[$l][0]; $h = $layers[$l][1]
    $img = [System.Drawing.Image]::FromFile($raw)
    $bmp = New-Object System.Drawing.Bitmap $w, $h, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $rect = New-Object System.Drawing.Rectangle 0, 0, $w, $h
    $g.DrawImage($img, $rect, $rect, [System.Drawing.GraphicsUnit]::Pixel)
    $g.Dispose(); $img.Dispose()
    $bmp.Save($png, [System.Drawing.Imaging.ImageFormat]::Png); $bmp.Dispose()
    "rendered scene_$l.png ($((Get-Item $png).Length) bytes)"
}
