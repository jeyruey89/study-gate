# 用电脑安装 / Install from a computer (ADB)

For developers, or when you want to build from source. Parents without a computer: see [install-tv.md](install-tv.md).

## Needs

- Windows + PowerShell, `adb` (Android platform-tools) on PATH, JDK 17 (`JAVA_HOME`), Android SDK platform 34 (`ANDROID_HOME`, default `%LOCALAPPDATA%\Android\Sdk`).
- On the TV: Android 8.0+, and **network ADB debugging** switched on in Developer options (switch it off again afterwards).

## Commands

```powershell
.\scripts\install.ps1 -TvHost <tv ip>             # build, install, grant both permissions, open settings (keeps settings and PIN)
.\scripts\install.ps1 -TvHost <tv ip> -SkipBuild  # install the APK already built
.\scripts\install.ps1 -TvHost <tv ip> -ResetPin   # forgot the parent PIN
.\scripts\install.ps1 -TvHost <tv ip> -TestQuiz   # quiz at the next YouTube open
.\scripts\install.ps1 -TvHost <tv ip> -SetAiKey   # type the AI API key on the computer
.\scripts\install.ps1 -TvHost <tv ip> -Uninstall
```

Build only: `.\gradlew.bat --no-daemon assembleRelease`. If Gradle fails on Unix sockets under a Windows profile path, set `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=<short folder>`.

The questions in `questions\*.json` are copied into the APK at build time. Check them with `python scripts\check-questions.py`.
