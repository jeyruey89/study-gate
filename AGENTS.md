# AGENTS.md — Study Gate (给开发者和 AI 助手)

Notes for people and coding agents working on this project. The user guide is [README.md](README.md).

## Setup

- Needs `adb` on PATH, JDK 17 (`JAVA_HOME`), Android SDK platform 34 (`ANDROID_HOME`, default `%LOCALAPPDATA%\Android\Sdk`).
- Build and install: `.\scripts\install.ps1 -TvHost <tv ip>`. Build only: `.\gradlew.bat --no-daemon assembleRelease` (set `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=<short folder>` if Gradle fails on Unix sockets under a Windows profile path).
- Questions: edit `questions\*.json`; the build copies them into the APK assets (`copyQuestions` task in `app/build.gradle`).
- Network ADB (port 5555) must be switched on in the TV's Developer options before installing or testing. Switch it off afterwards.
- Release signing: optional `keystore.properties` (git-ignored: `storeFile`, `storePassword`, `keyAlias`, `keyPassword`); otherwise the local debug key.

## Code map (`app\src\main\java\local\studygate\`)

`GuardService` (foreground app via UsageStats, watch timer, pause/play media keys) · `QuizOverlay` (quiz window, help flow, parent long-Back menu, TTS + volume boost) · `QuestionBank` (load/select/format) · `PinPad` (shuffled PIN) · `SettingsActivity` · `AiGenerator` (Claude via the official Anthropic Java SDK with `fallbacks: "default"`; OpenAI-compatible via HTTP) · `AiJob` · `QuestionSync` + `SyncJob` (manual "Update questions now": question files from a GitHub folder via the contents API into `files/synced/`; default repo is the public project repo; same-id questions override built-in ones, never replace the whole bank; token only via settings or ADB `SET_SYNC`; no scheduled sync) · `Receivers` (boot; ADB-only admin broadcasts guarded by DUMP) · `Prefs` (settings, counters, adaptive difficulty) · `T` (zh/en UI) · `Ui` (high-contrast button style).

## Behaviour to keep

- Adaptive difficulty: per subject, last 8 results; at least 6 results and 85% right raises the subject one age level, 40% or less lowers it, then the window resets (`Prefs.adapt/level`, used in `QuestionBank.next/record`). The bank covers ages 6 to 9 (8 and 9 are the `*-age8-9.json` files, 30 per subject per age); outside that range the child gets the nearest age, and AI or updated questions can cover more.
- The settings screen has no permanent launcher tile on purpose (children must not find it): TV Settings > Apps > Study Gate > Open, or hold Back 3 s on the quiz screen, then the PIN. The one exception is the `SetupTile` activity-alias, which is enabled only while no PIN is set (`Prefs.syncTile`, called from `setPin`, `clearPin` and the boot/update receiver) so a PC-less first install is findable.
- First-run setup: `SettingsActivity` shows a "first-time setup" block with buttons opening the overlay and usage-access system pages until both are granted (`onResume` refreshes it). `install.ps1` still grants both over ADB.
- **The parent PIN is the owner's: never set or enter it from a computer or an agent.** Only a salted hash is stored.
- Testing: `.\scripts\install.ps1 -TvHost <ip> -TestQuiz`, then open YouTube. Holding Back 3 s cannot be injected over ADB; test it on the real remote.
- No secrets or identifiers in commits: no TV addresses, Wi-Fi names, account emails or API keys; use `<tv ip>` in docs.

- Time limits: `Prefs.lockReason` ("bed" / "limit", bedtime may cross midnight) is checked in `GuardService.step` before the quiz; a lock shows `QuizOverlay.showLock`, does not count watch time, and the parent long-Back menu pause still overrides it. Both off by default.

## Repo layout and releases

`scripts\` (install, release, check-questions) · `docs\` (install-tv, install-adb, privacy, releasing) · `questions\` (CC BY-NC-SA) · code MIT. Releases are signed locally with `scripts\release.ps1` (see `docs\releasing.md`); never commit `keystore.properties` or a `.jks`. CI (`.github\workflows\ci.yml`) validates the questions and builds with the debug key.

- Synced questions: `QuestionBank.all` loads built-in, then `files/synced/*.json` (override by id), then AI. Keep the host fixed to api.github.com, validate every question with `fromJson` + `QuestionSync.safe` (plain ids: ids are stored comma-separated), and save only the questions that passed. Sync must stay manual: do not add a scheduled job.
- PIN entry goes through `Prefs.attemptPin` (persistent escalating lockout); never call `checkPin` directly from UI code.

- Optional question fields (`QuestionBank.fromJson`): `difficulty` (steers `choose`, never excludes), `image` (`Images`: plain `.png` names, file in `files/images/` from sync or in assets; a question with a missing picture is dropped at load), `festival` (`Festival`: ordinary choice leaves festival questions out; in season about 1 in 3 questions is one). Packs (`Packs`: https URL / file picker / external `packs` inbox, loaded last, same checks as sync, no pictures of their own). `scripts/make-pictures.py` regenerates `questions/pictures.json` and `questions/images/`.

## Ideas not built yet

Picture questions with photos or drawings (only generated shapes so far), packs that carry their own pictures, festival dates after 2029.
