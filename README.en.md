# Study Gate 学习锁

[中文](README.md) · [Install without a computer](docs/install-tv.md) · [Privacy](docs/privacy.md) · [Changelog](CHANGELOG.md)

After a set time watching YouTube / SmartTube (you choose which apps to guard), the TV **pauses the video and shows quiz questions**. When the child answers enough of them with the remote, the video resumes.

## How it works

| | |
|---|---|
| Default rule | A quiz every **15 minutes** of watching; **2 correct answers** needed. A wrong answer adds one more question and a 30 s wait. |
| Hard to bypass | The timer and owed questions are saved: Home, switching apps or restarting the TV do not reset them. The remote's play keys do nothing during a quiz. |
| 🔊 Read aloud | Questions and the A/B/C/D options are read out; the volume is raised 3 steps while reading, then restored. |
| 🙋 Ask Mum/Dad | The child presses the help button, the TV calls out, a parent presses "Parent is here" and enters the PIN: two wrong options go away and the parent gets a hint. Solving it together earns a 🤝 team star (once per break, max 5 a day). |
| 📺 Parents watching | **Hold Back for 3 s** on the quiz screen, enter the PIN, then pause for 1 h / 2 h / today / until restart, or open settings. |
| ⏰ Time limits | Optional **daily limit** (30–180 min) and **bedtime lock** (e.g. 21:00–07:00). At the limit the screen shows a message; a parent can pause with the PIN. Off by default. |
| 📈 Adaptive | Each subject moves one age level up when the child gets 85%+ right, down at 40% or less. |
| ⚙ Settings | Parent mode, or TV Settings > Apps > Study Gate > Open. There is no Home-screen icon after setup. PIN required. |

## Question bank (1420 questions, `questions\`)

Each question belongs to one age: 6 (kindergarten, KSPK) 500 questions, 7 (Year 1, KSSR) 500, 8 (Year 2) 210, 9 (Year 3) 210 (30 per subject per age, in the `*-age8-9.json` files). The age 8 and 9 questions are in the repository: press *Update questions now* in settings to get them; they ship inside the APK from the next release. Subjects: maths, Chinese, English, Malay, science, general knowledge, geography (maths, science, general and geography are bilingual Chinese + English). Edit `questions\*.json`, check with `python scripts\check-questions.py`, then rebuild. Older children get age-7 questions, or AI questions written for their actual age.

## Question update (from GitHub, manual)

Settings > Question update > *Update questions now* downloads new or changed questions from the project's public repository, with no reinstall. It only runs when you press the button; there is no automatic sync. You can point it at your own repository instead. See [docs/question-sync.md](docs/question-sync.md).

## Optional AI questions

Settings > AI questions: choose **Claude** (default `claude-opus-5-5`, or a cheaper model) or any **OpenAI-compatible** service (DeepSeek, Qwen, OpenAI, Ollama), enter an API key, and pick daily or weekly: 20 new questions per run, checked for format, language and duplicates before they are added. Only used when you turn it on; see [privacy](docs/privacy.md).

## Install

- **Parents, no computer:** download the APK from **Releases** and follow [docs/install-tv.md](docs/install-tv.md). The app has a two-step first-time setup that opens the permission pages for you.
- **Developers:** [docs/install-adb.md](docs/install-adb.md) (`scripts\install.ps1`; needs adb, JDK 17, Android SDK).

Needs Android TV / Google TV, Android 8.0 (API 26)+. Permissions: display over other apps (the quiz window) and usage access (which app is in front); INTERNET only for optional AI questions. Tested only on a Sony XR-75X90L (Google TV 12): other TVs may need tweaks (no TTS engine, aggressive battery savers killing the service). Feedback welcome.

## License

Code: [MIT](LICENSE). Question bank (`questions\`): [CC BY-NC-SA 4.0](questions/LICENSE) (non-commercial sharing and adaptation with credit, under the same license).
