# Build Study Gate and install it on an Android TV over ADB. Needs: the TV's network ADB debugging switched on,
# `adb` on the PATH (Android platform-tools), and, to build, a JDK 17 (JAVA_HOME) and the Android SDK (ANDROID_HOME).
#
#   .\scripts\install.ps1 -TvHost <ip>                     build (with the question bank in questions\), install, grant permissions
#   .\scripts\install.ps1 -TvHost <ip> -SkipBuild         install the APK already built
#   .\scripts\install.ps1 -TvHost <ip> -ResetPin          forgot the parent PIN: clear it (set a new one in the app)
#   .\scripts\install.ps1 -TvHost <ip> -TestQuiz          make a quiz appear the next time a guarded app is open
#   .\scripts\install.ps1 -TvHost <ip> -SetAiKey          type the AI API key here instead of on the TV remote
#   .\scripts\install.ps1 -TvHost <ip> -SetSync owner/repo   sync the question bank from a GitHub repository (asks for a
#                                                          read-only token; leave it empty for a public repository)
#   .\scripts\install.ps1 -TvHost <ip> -Uninstall         remove the app
#
# The TV address can also come from the TV_HOST environment variable. Never put a real address in a file you share.
param(
    [string]$TvHost = $env:TV_HOST,
    [int]$Port = 5555,
    [string]$SetSync, [switch]$SkipBuild, [switch]$ResetPin, [switch]$TestQuiz, [switch]$SetAiKey, [switch]$Uninstall
)
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $PSScriptRoot   # the project root (this script lives in scripts\)
$pkg = 'local.studygate'
# The backslash keeps the TV's shell from reading $Admin as an (empty) variable.
$admin = "am broadcast -n $pkg/.Receivers\`$Admin -a"

if (-not $TvHost) { throw 'Give the TV address: -TvHost <ip> (or set TV_HOST).' }
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    throw 'adb not found. Install Android platform-tools and put adb on the PATH.'
}
$target = "${TvHost}:$Port"
function Invoke-Tv([string]$cmd) {
    & adb -s $target shell $cmd
    if ($LASTEXITCODE -ne 0) { throw "adb command failed: $cmd" }
}
function Invoke-Admin([string]$action, [string]$extra = '') {
    $out = (& adb -s $target shell "$admin $pkg.$action $extra") -join ' '
    if ($LASTEXITCODE -ne 0) { throw "adb command failed: $action" }
    if ($out -notmatch 'data="') { throw "The app on the TV did not answer ($action). Is Study Gate 1.1.0 or newer installed? Reply: $out" }
    return $out
}
& adb connect $target | Out-Null

if ($ResetPin) { Invoke-Admin RESET_PIN | Out-Null; Write-Host 'PIN cleared.'; return }
if ($TestQuiz) { Invoke-Admin QUIZ_NOW | Out-Null; Write-Host 'A quiz is due: open a guarded app.'; return }
if ($Uninstall) { Invoke-Tv "pm uninstall $pkg"; return }
if ($SetAiKey) {
    $s = Read-Host 'API key' -AsSecureString
    $key = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
    if ($key -notmatch '^[A-Za-z0-9_\-\.]+$') { throw 'that does not look like an API key' }
    Invoke-Admin SET_AI_KEY "--es key $key" | Out-Null
    Write-Host 'Saved on the TV. Choose the provider and model in the app settings.'
    return
}

if ($SetSync) {
    if ($SetSync -notmatch '^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$') { throw 'use the form owner/repo' }
    $s = Read-Host 'GitHub token (fine-grained, Contents: read-only; empty for a public repo)' -AsSecureString
    $tok = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
    if ($tok -and $tok -notmatch '^[A-Za-z0-9_\-]+$') { throw 'that does not look like a GitHub token' }
    $extra = if ($tok) { " --es token $tok" } else { '' }
    Invoke-Admin SET_SYNC "--es repo $SetSync$extra" | Out-Null
    Write-Host 'Saved on the TV; the first sync is running. See the result in the app settings > Question sync.'
    return
}

$apk = Join-Path $here 'app\build\outputs\apk\release\app-release.apk'
if (-not $SkipBuild) {
    if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17.' }
    if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    # Gradle's daemon needs Unix sockets, which Java cannot create under some Windows profile paths: use a short folder.
    $tmp = Join-Path $here '.tmp'
    New-Item -ItemType Directory -Force $tmp | Out-Null
    $env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$tmp"
    Push-Location $here
    try {
        if (-not (Test-Path local.properties)) {
            "sdk.dir=$($env:ANDROID_HOME -replace '\\', '\\')" | Out-File -Encoding ascii local.properties
        }
        .\gradlew.bat --no-daemon assembleRelease -q --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed' }
    } finally { Pop-Location; Remove-Item env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue }
}
if (-not (Test-Path $apk)) { throw "APK not found: $apk" }

& adb -s $target install -r $apk
if ($LASTEXITCODE -ne 0) { throw 'adb install failed' }
Invoke-Tv "appops set $pkg SYSTEM_ALERT_WINDOW allow; appops set $pkg GET_USAGE_STATS allow; am start -n $pkg/.SettingsActivity >/dev/null; echo done"
Write-Host 'Installed. The settings screen is open on the TV (parent PIN).'
