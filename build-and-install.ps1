# Builds Station Home and installs it on the TV as the Home screen.
# Needs: ADB debugging on at the TV, JDK 17, Android SDK platform 34 + build-tools 34.0.0, adb.
# Usage: powershell -ExecutionPolicy Bypass -File build-and-install.ps1 -TvHost <tv ip>
param([Parameter(Mandatory = $true)][string]$TvHost)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if (-not $env:JAVA_HOME) { $env:JAVA_HOME = (Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory | Where-Object Name -like 'jdk-17*' | Select-Object -First 1).FullName }
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
if (-not (Test-Path local.properties)) { "sdk.dir=$($env:ANDROID_HOME -replace '\', '/')" | Out-File -Encoding ascii local.properties }
$adb = (Get-Command adb -ErrorAction SilentlyContinue).Source
if (-not $adb) { $adb = (Get-ChildItem "$env:LOCALAPPDATA\Microsoft\WinGet\Packages\Google.PlatformTools*\platform-tools\adb.exe" | Select-Object -First 1).FullName }
if (-not $adb) { throw 'adb not found: winget install Google.PlatformTools' }

.\gradlew.bat --no-daemon -q --console=plain assembleRelease
if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed; nothing was sent to the TV' }
& $adb connect "${TvHost}:5555" | Out-Null
& $adb -s "${TvHost}:5555" install -r app\build\outputs\apk\release\app-release.apk
if ($LASTEXITCODE -ne 0) { throw 'install failed; Home was left as it was' }
& $adb -s "${TvHost}:5555" shell cmd package set-home-activity home.station/.MainActivity
& $adb -s "${TvHost}:5555" shell input keyevent HOME
