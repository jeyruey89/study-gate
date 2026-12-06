# Build a signed release APK, write its SHA-256 checksum, and (with -Publish) create a DRAFT GitHub release.
#
#   .\scripts\release.ps1               build + sign + checksum into .\dist\
#   .\scripts\release.ps1 -Publish      also create a draft release v<versionName> with `gh` (review it on GitHub, then publish)
#
# Needs: JDK 17 (JAVA_HOME), Android SDK (ANDROID_HOME), and keystore.properties next to settings.gradle
# (storeFile, storePassword, keyAlias, keyPassword). Without it the APK would be signed with a debug key, so this
# script refuses to run. Signing happens on this computer on purpose: the key never goes to GitHub.
# Before a release: raise versionCode (and versionName) in app\build.gradle and add the version to CHANGELOG.md.
param([switch]$Publish)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Push-Location $root
try {
    if (-not (Test-Path keystore.properties)) {
        throw 'keystore.properties not found. Create a release key first (see docs/releasing.md); a debug-signed APK must not be released.'
    }
    if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17.' }
    if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    $gradle = Get-Content app\build.gradle -Raw
    if ($gradle -notmatch "versionName\s+'([^']+)'") { throw 'versionName not found in app\build.gradle' }
    $version = $Matches[1]
    if (-not (Select-String -Path CHANGELOG.md -Pattern ([regex]::Escape("## $version")) -Quiet)) {
        throw "CHANGELOG.md has no '## $version' section."
    }

    $tmp = Join-Path $root '.tmp'
    New-Item -ItemType Directory -Force $tmp | Out-Null
    $env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$tmp"
    .\gradlew.bat --no-daemon clean assembleRelease -q --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed' }
    Remove-Item env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue

    New-Item -ItemType Directory -Force dist | Out-Null
    $apk = "dist\studygate-$version.apk"
    Copy-Item app\build\outputs\apk\release\app-release.apk $apk -Force
    $hash = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLower()
    "$hash  studygate-$version.apk" | Out-File -Encoding ascii "$apk.sha256"
    Write-Host "Built $apk"
    Write-Host "SHA-256 $hash"

    if ($Publish) {
        if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'GitHub CLI (gh) not found.' }
        # Release notes: the CHANGELOG section of this version.
        $notes = (Get-Content CHANGELOG.md -Raw) -replace "(?s).*?## $([regex]::Escape($version))[^\r\n]*\r?\n", '' -replace "(?s)\r?\n## .*", ''
        $notes += "`n`nSHA-256: ``$hash```nInstall guide: docs/install-tv.md"
        $notesFile = Join-Path $tmp 'release-notes.md'
        Set-Content -Path $notesFile -Value $notes -Encoding utf8
        gh release create "v$version" $apk "$apk.sha256" --draft --title "Study Gate $version" --notes-file $notesFile
        if ($LASTEXITCODE -ne 0) { throw 'gh release create failed' }
        Write-Host 'Draft release created. Review it on GitHub, then publish it.'
    }
} finally {
    Pop-Location
    Remove-Item env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue
}
