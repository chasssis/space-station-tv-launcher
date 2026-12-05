# Removes Station Home. The CleanYourTV launcher (com.gathin.tvhome) is still installed and takes Home back.
# Usage: powershell -ExecutionPolicy Bypass -File uninstall.ps1 -TvHost <tv ip>
param([Parameter(Mandatory = $true)][string]$TvHost)
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Google.PlatformTools*\platform-tools\adb.exe" | Select-Object -First 1).FullName }
& $adb connect "${TvHost}:5555" | Out-Null
& $adb -s "${TvHost}:5555" shell cmd package set-home-activity com.gathin.tvhome/.MainActivity
& $adb -s "${TvHost}:5555" uninstall home.station
& $adb -s "${TvHost}:5555" shell input keyevent HOME
