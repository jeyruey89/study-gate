# Releasing (maintainer notes)

Releases are built and signed **on the maintainer's computer**, never in GitHub Actions: the signing key must not leave it.

## One-time: create the release key

```powershell
keytool -genkeypair -v -keystore studygate-release.jks -alias studygate -keyalg RSA -keysize 4096 -validity 10000
```

Create `keystore.properties` next to `settings.gradle` (git-ignored, never commit it or the `.jks`):

```
storeFile=studygate-release.jks
storePassword=<your store password>
keyAlias=studygate
keyPassword=<your key password>
```

Back the `.jks` and the passwords up in a password manager. If the key is lost, nobody can update the app without uninstalling it (which wipes their settings and PIN). If it leaks, anyone can publish updates Android will accept.

## Each release

1. Raise `versionCode` and `versionName` in `app\build.gradle`.
2. Add a `## <versionName>` section to `CHANGELOG.md`.
3. Run `python scripts\check-questions.py`.
4. `.\scripts\release.ps1` builds, signs and writes `dist\studygate-<version>.apk` and its `.sha256`.
5. Install it on the TV and run through [install-tv.md](install-tv.md) once (first-time setup, a test quiz, a bedtime/limit test, holding Back 3 s on the real remote).
6. `.\scripts\release.ps1 -Publish` creates a **draft** GitHub release. Read it on GitHub, then publish.
