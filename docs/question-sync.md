# 题库同步 / Question sync from GitHub

App 可以从一个 GitHub 仓库的文件夹（默认 `questions/`）下载题库 JSON，不用重新编译、重新安装。**只有家长在设置里按「更新题库」才会联网，没有自动同步。**
The app can fetch question JSON files from a folder of a GitHub repository (default `questions/`), with no rebuild or reinstall. **It only does so when a parent presses "Update questions now" in settings: there is no automatic sync.**

## 中文

**规则**
- 同步的题目和内置题一样要通过格式检查（4 个不同选项、答案 0–3、语言齐全）。没有任何有效题目的文件会被忽略。
- 同 `id` 的题目**覆盖**内置题；新的 `id` 会**新增**。所以同步失败或仓库是空的，也不会让孩子没题可答。
- 只有文件内容变了（Git SHA 不同）才重新下载。仓库里删掉的文件，电视上也会删掉。
- 只连 `api.github.com`（HTTPS），地址不可改；一个文件最多 6 MB，最多 30 个文件。

**设置（任选一种）**
1. 在电视上：设置 > 题库更新，点「🔄 更新题库」。默认仓库是项目的公开仓库，不用填 Token；用自己的仓库就改「仓库」。
2. 用电脑：`.\scripts\install.ps1 -TvHost <电视IP> -SetSync 你的用户名/study-gate`（会安全地询问 Token，不用在遥控器上输入）。

**只有私有仓库才需要 Token（公开仓库不需要）**：GitHub > Settings > Developer settings > Personal access tokens > *Fine-grained tokens* > 只选这一个仓库，权限只给 **Contents: Read-only**，设一个到期时间。Token 保存在电视 App 的私有存储里，只能读，不能改仓库；泄露了就在 GitHub 上删除它。

**改题库的流程**：在电脑上改 `questions\*.json` → `python scripts\check-questions.py` → 提交并推送 → 在电视上点「更新题库」就更新。要新增文件，文件名只能用字母、数字、`_`、`-`，扩展名 `.json`。

提示：孩子答对过的题不会再出现（设置里可以看到数量，也可以「重置」）。题库用完时，更新题库就有新题。

## English

- Synced questions pass the same checks as the built-in ones; a file with no valid question is ignored.
- A synced question with the same `id` **replaces** the built-in one, a new `id` is **added**. A failed or empty sync can never leave the child without questions.
- Only plain ids (letters, digits, `_`, `-`) and texts up to 300 characters are accepted. A file is downloaded only when its Git SHA changed; files deleted from the repository are deleted on the TV. Only `api.github.com` over HTTPS is contacted (not configurable); at most 30 files of 6 MB each.
- **Use it** on the TV: Settings > Question update > *Update questions now*. The default repository is the project's public one, so no token is needed; to use your own repository, change the repository field. Or from a computer: `.\scripts\install.ps1 -TvHost <tv ip> -SetSync owner/study-gate`, which asks for the token privately.
- **Private repository:** create a *fine-grained personal access token* limited to this one repository with only **Contents: Read-only** and an expiry date. It is kept in the app's private storage and cannot change the repository. A public repository needs no token.
- **Workflow:** edit `questions\*.json`, run `python scripts\check-questions.py`, commit and push; press *Update questions now* on the TV. File names: letters, digits, `_` and `-`, ending in `.json`.
