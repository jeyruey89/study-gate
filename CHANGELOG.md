# Changelog

## 1.1.0

- New: daily watching limit (30–180 min) and bedtime lock (e.g. 21:00–07:00). Both off by default. A parent can still pause with the PIN (hold Back 3 s).
- New: first-time setup inside the app. Buttons open the two system permission pages, so no computer is needed. A setup tile shows on the TV Home screen until a parent PIN is set, then disappears.
- New: **Update questions now** button: downloads new questions from the project's public GitHub repository (or your own) without reinstalling. Manual only, nothing syncs by itself. See docs/question-sync.md.
- Security: wrong-PIN lockout is now saved and grows (5/10/20/40/60 min) for both the quiz screen and settings; GitHub downloads are limited to api.github.com with validated ids and sizes; CI token is read-only; added SECURITY.md.
- Child's age: pick from a row of number buttons or type any age from 3 to 18 (replaces the single button that cycled through ages).
- Settings screen: the option in focus is bright yellow with a thick white border (like the quiz answers), switched-on options rest on green, and text fields get a yellow border when focused.
- New: adaptive difficulty per subject (up when easy, down when hard).
- Project: MIT license for code, CC BY-NC-SA 4.0 for the question bank; install script moved to `scripts\`; CI checks the question bank and builds the app.

## 1.0

- First version: quiz after N minutes of YouTube / SmartTube, read-aloud, ask-a-parent help, parent pause, optional AI questions.
