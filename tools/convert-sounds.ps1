# Regenerates every Faceless sound and converts it to .ogg for Minecraft.
# Run from the project folder:  powershell -File tools/convert-sounds.ps1
$ErrorActionPreference = "Stop"
Set-Location (Split-Path $PSScriptRoot -Parent)

$ffmpeg = (Get-Command ffmpeg -ErrorAction SilentlyContinue).Source
if (-not $ffmpeg) {
    $ffmpeg = Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages" -Recurse -Filter ffmpeg.exe -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $ffmpeg) { throw "ffmpeg not found. Install it with: winget install Gyan.FFmpeg.Essentials" }

& java tools/GenSounds.java
$out = "src/main/resources/assets/faceless/sounds"
New-Item -ItemType Directory -Force $out | Out-Null
foreach ($wav in Get-ChildItem build/gen-sounds -Filter *.wav) {
    $ogg = Join-Path $out ($wav.BaseName + ".ogg")
    & $ffmpeg -y -loglevel error -i $wav.FullName -ac 1 -c:a libvorbis -q:a 5 $ogg
    Write-Output "  $($wav.BaseName).ogg"
}
