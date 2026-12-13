# Open the target screen first. Resets frame counters only. No taps, app data or screenshots.
param(
    [Parameter(Mandatory = $true)][string]$Serial,
    [ValidateRange(5, 120)][int]$Seconds = 20
)
$ErrorActionPreference = 'Stop'
$package = 'io.github.deeplycoffee.mutsumi'
$process = adb -s $Serial shell pidof -s $package
if ($LASTEXITCODE -ne 0 -or !$process) { throw 'Open the ledger on the selected device first.' }

adb -s $Serial shell dumpsys gfxinfo $package reset | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Cannot reset frame counters.' }
Write-Host "Scroll on the selected screen for $Seconds seconds."
Start-Sleep -Seconds $Seconds
$report = (adb -s $Serial shell dumpsys gfxinfo $package) -join [Environment]::NewLine
if ($LASTEXITCODE -ne 0 -or (adb -s $Serial shell pidof -s $package) -ne $process) {
    throw 'App disconnected or restarted. Repeat this run.'
}

function Read-FrameCounter([string]$Pattern) {
    if ($report -match $Pattern) { return [int]$Matches[1] }
    throw "Frame metric unavailable: $Pattern"
}
$total = Read-FrameCounter 'Total frames rendered:\s*(\d+)'
if ($total -lt 100) { throw 'Too few frames. Try a longer sample with continuous scrolling.' }
$janky = Read-FrameCounter 'Janky frames:\s*(\d+)'
[pscustomobject]@{
    Frames = $total
    Janky = $janky
    JankyPercent = [math]::Round(100.0 * $janky / $total, 2)
    MedianMs = Read-FrameCounter '50th percentile:\s*(\d+)ms'
    P95Ms = Read-FrameCounter '95th percentile:\s*(\d+)ms'
    P99Ms = Read-FrameCounter '99th percentile:\s*(\d+)ms'
}
