# Changelog

## 1.1.0

- New: daily watching limit (30–180 min) and bedtime lock (e.g. 21:00–07:00). Both off by default. A parent can still pause with the PIN (hold Back 3 s).
- New: first-time setup inside the app. Buttons open the two system permission pages, so no computer is needed. A setup tile shows on the TV Home screen until a parent PIN is set, then disappears.
- New: question sync from a GitHub repository (private repos with a read-only token): update the question bank without reinstalling. See docs/question-sync.md.
- New: adaptive difficulty per subject (up when easy, down when hard).
- Project: MIT license for code, CC BY-NC-SA 4.0 for the question bank; install script moved to `scripts\`; CI checks the question bank and builds the app.

## 1.0

- First version: quiz after N minutes of YouTube / SmartTube, read-aloud, ask-a-parent help, parent pause, optional AI questions.
