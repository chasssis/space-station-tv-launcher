# Removes Station Home and hands Home back to Sony's stock launcher, which is re-enabled first so the
# TV is never left without a Home screen. Needs ADB debugging on at the TV.
# Usage: powershell -ExecutionPolicy Bypass -File uninstall.ps1 -TvHost <tv ip>
param([Parameter(Mandatory = $true)][string]$TvHost)
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Google.PlatformTools*\platform-tools\adb.exe" | Select-Object -First 1).FullName }
& $adb connect "${TvHost}:5555" | Out-Null
& $adb -s "${TvHost}:5555" shell pm enable --user 0 com.google.android.tvlauncher
& $adb -s "${TvHost}:5555" shell cmd package set-home-activity com.google.android.tvlauncher/.MainActivity
$homeNow = (& $adb -s "${TvHost}:5555" shell "cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1") -join ''
if ($homeNow -notlike 'com.google.android.tvlauncher/*') { throw "Home resolves to '$homeNow', not the stock launcher; Station Home was left installed" }
& $adb -s "${TvHost}:5555" uninstall home.station
& $adb -s "${TvHost}:5555" shell input keyevent HOME
