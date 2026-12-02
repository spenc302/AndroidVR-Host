param(
    [Parameter(Mandatory=$true)][string]$BuildDirectory,
    [string]$OutputDirectory = "$PSScriptRoot/../dist/openvr-driver"
)

$ErrorActionPreference = "Stop"
$driverName = "androidvr"
$sourcePackage = Join-Path $PSScriptRoot "../openvr-driver"
$binary = Join-Path $BuildDirectory "steamvr-driver/androidvr/bin/win64/driver_androidvr.dll"

if (-not (Test-Path $binary)) {
    throw "Driver DLL not found: $binary. Build the native Windows SteamVR driver target first."
}

$destination = [System.IO.Path]::GetFullPath($OutputDirectory)
$driverRoot = Join-Path $destination $driverName
$binDirectory = Join-Path $driverRoot "bin/win64"

New-Item -ItemType Directory -Force -Path $binDirectory | Out-Null
Copy-Item -Force $binary (Join-Path $binDirectory "driver_androidvr.dll")
Copy-Item -Force (Join-Path $sourcePackage "driver.vrdrivermanifest") $driverRoot
Copy-Item -Recurse -Force (Join-Path $sourcePackage "resources") $driverRoot

Write-Host "Packaged AndroidVR SteamVR driver at: $driverRoot"
Write-Host "This script does not register or enable the driver in SteamVR."
