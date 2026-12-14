# Run from any directory. No automatic installation, clearing of data, or upload of logs.
[CmdletBinding()]
param(
  [switch]$Install,
  [string]$Serial = "",
  [switch]$SkipLint
)
$ErrorActionPreference = "Stop"
$Root = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
function Run-Native([string]$Exe, [string[]]$Arguments) {
  & $Exe @Arguments
  if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}
Push-Location $Root
try {
  $tasks = @(":app:testDebugUnitTest", ":app:assembleDebug", ":app:assembleDebugAndroidTest")
  if (-not $SkipLint) { $tasks += ":app:lintDebug" }
  Run-Native ".\gradlew.bat" (@("--stacktrace") + $tasks)
  Run-Native "python" @("scripts/ci/check-test-results.py", "app/build/test-results/testDebugUnitTest")
  $apk = Join-Path $Root "app\build\outputs\apk\debug\app-debug.apk"
  if (-not (Test-Path $apk)) { throw "APK missing." }
  Write-Host "Local build and executed unit tests passed. Emulator/device tests are separate."
  Write-Host $apk
  if ($Install) {
    if ([string]::IsNullOrWhiteSpace($Serial)) { throw "Specify -Serial using adb devices; never guess a device." }
    if ($Serial -notmatch '^[A-Za-z0-9._:-]+$') { throw "Invalid device serial." }
    $state = & adb -s $Serial get-state
    if ($LASTEXITCODE -ne 0 -or ($state | Out-String).Trim() -ne "device") { throw "Device is not connected or authorized." }
    # Preserve data. A signature mismatch is an error, never uninstall/reinstall automatically.
    Run-Native "adb" @("-s", $Serial, "install", "-r", $apk)
    Write-Host "Installed on selected device. No data was cleared by this script."
  }
} finally {
  Pop-Location
}
