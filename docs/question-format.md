# 题目格式 / Question format

## 中文

题库文件是一个 JSON 列表（`questions/*.json`），也是「题包」和 GitHub 更新使用的格式。每道题：

```json
{
  "id": "my-001", "subject": "general", "age": 7,
  "q": {"zh": "…", "en": "…"},
  "options": [{"zh": "…", "en": "…"}, {…}, {…}, {…}],
  "answer": 2,
  "explain": {"zh": "…", "en": "…"},
  "difficulty": 2, "image": "shape-circle.png", "festival": "cny"
}
```

- 必填：`id`（字母、数字、`-`、`_`，最长 64）、`subject`、`age`（6–9 为内置范围）、`q`、4 个不同的 `options`、`answer`（0–3）。
- 科目语言：`chinese` 只用 `zh`，`english` 只用 `en`，`malay` 只用 `ms`，其他科目要 `zh` + `en`。
- **`difficulty`（可选）1 简单 / 2 中等 / 3 较难**：只在同一年龄的题目里挑选，孩子某科答得好就多出较难的，答得差就多出较容易的；不填也完全正常。
- **`image`（可选）**：图片文件名（小写字母、数字、`-`、`_`，`.png`，≤ 300 KB）。图片放在 `questions/images/`，随 App 打包，也会在「更新题库」时一起下载。找不到图片的题不会出现。题包不能自带图片，只能用 App 或更新里已有的图片。`python scripts/make-pictures.py` 生成内置的图片题。
- **`festival`（可选）**：`cny`、`midautumn`、`dragonboat`、`hariraya`、`deepavali`、`christmas`、`wesak`、`merdeka`、`kaamatan`、`qingming`。节日题平时不会出现，只在节日前约 10 天到节日后 3 天出现，期间约每 3 题有 1 题是节日题。农历 / 伊斯兰历节日的日期是估算的，写在 `Festival.java`，目前列到 2029 年。
- 检查：`python scripts/check-questions.py`。

## 题包 / Question packs

设置 → 题包：输入 https 网址，或「从 U 盘 / 文件选择」，或把 `.json` 文件复制到电视的 `Android/data/local.studygate/files/packs/` 后按「导入 packs 文件夹」（电脑上：`adb shell am broadcast -n local.studygate/.Receivers\$Admin -a local.studygate.IMPORT_PACKS`）。每道题都会检查，只保存通过的题；题包只能新增或替换同 id 的题，不能删除题；在设置里可以移除题包。

## English

A question file is a JSON list (`questions/*.json`); packs and the GitHub update use the same format. Required: `id` (letters, digits, `-`, `_`, max 64), `subject`, `age`, `q`, four different `options`, `answer` (0–3). Single-language subjects use one language, the others need `zh` + `en`.

Optional fields:

- `difficulty` 1, 2 or 3. It only chooses among questions of the same age: a subject the child is good at prefers harder ones, a weak one easier ones. Leaving it out is fine.
- `image`: a small PNG name (≤ 300 KB) in `questions/images/`. Built into the app and downloaded by the update. A question whose picture is missing is not asked. Packs cannot carry pictures. `python scripts/make-pictures.py` regenerates the built-in picture questions.
- `festival`: one of the keys above. Festival questions are only asked from about 10 days before to 3 days after the festival, about one question in three. Lunar and Islamic dates are approximate and listed in `Festival.java` (to 2029).

Packs: Settings → Question packs: an https address, the file picker (USB stick), or copy `.json` files into the TV's `Android/data/local.studygate/files/packs/` and press the import button (or the `IMPORT_PACKS` ADB broadcast). Every question is checked, only passing ones are saved, a pack can add or replace questions by id but never remove any, and each pack can be removed in settings.
