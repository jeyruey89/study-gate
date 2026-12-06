# 隐私 / Privacy

**中文**
- Study Gate 没有账号、没有统计服务器、没有广告，不上传任何数据。
- 所有设置、成绩、星星和家长密码（只存加盐哈希）都只保存在这台电视的 App 私有存储里；卸载即删除。
- 只有两个**可选**功能会联网（默认都关闭）。**AI 出题**：只有家长开启并填了 API Key 才会用。此时 App 会把「孩子年龄、已开启的科目、已有题目的开头几个字」发给你选的 AI 服务商（Anthropic 或 OpenAI 兼容服务）来生成新题；孩子的答题记录、姓名、观看内容不会发送。API Key 保存在电视上，请使用有额度上限的 Key。
- **题库更新**只在家长按下「更新题库」时才联网，只访问 `api.github.com` 下载题库文件；如果是私有仓库，会带上你填的只读 Token。没有自动同步，也不发送任何孩子的资料。
- 使用情况访问权限只用来判断现在开着哪个 App，不记录观看了什么内容。

**English**
- No accounts, no analytics server, no ads, nothing is uploaded.
- Settings, results, stars and the parent PIN (salted hash only) stay in the app's private storage on the TV and are deleted on uninstall.
- Only two **optional** features use the network (both off by default). **AI questions**, used only if a parent turns it on and enters an API key. It sends the child's age, the enabled subjects and the first words of some existing AI questions (to avoid repeats) to the provider you chose (Anthropic, or an OpenAI-compatible service). Answers, names and what was watched are never sent. The key is stored on the TV: use one with a spending limit.
- **Question update** contacts the network only when a parent presses "Update questions now", and only `api.github.com`, to download question files (your read-only token is sent if the repository is private). There is no automatic sync, and no child data is sent.
- Usage access is only used to see which app is in front; it does not record what is watched.
